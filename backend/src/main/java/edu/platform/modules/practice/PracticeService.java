package edu.platform.modules.practice;

import static edu.platform.core.modules.ModuleAccess.*;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import edu.platform.core.auth.Access;
import edu.platform.core.file.UserFileService;
import edu.platform.core.modules.ModuleAccess;
import edu.platform.core.modules.ModuleEntry;
import edu.platform.core.notification.NotificationService;
import edu.platform.modules.practice.PracticeExtMapper.OutcomeRow;
import edu.platform.modules.practice.PracticeExtMapper.RecordRow;
import edu.platform.modules.practice.PracticeExtMapper.Timeline;
import edu.platform.modules.practice.PracticeMapper.Participant;
import edu.platform.modules.practice.PracticeMapper.Project;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class PracticeService implements ModuleEntry {
    record Input(@Positive long classId, Long scopeOrgId, @NotBlank @Size(max=100) String title,
                 @NotBlank @Size(max=2000) String description,
                 @Pattern(regexp = "OFFLINE|ONLINE") String mode,
                 @NotNull @Positive @Digits(integer=4, fraction=2) BigDecimal hours,
                 @NotNull LocalDateTime startsAt, @NotNull LocalDateTime endsAt,
                 Long leaderId, @Size(max=1000) String requirement,
                 List<@Pattern(regexp = "PNG|JPEG|PDF|DOCX|XLSX") String> allowedTypes,
                 Boolean issueCertificate, List<Long> unitIds) {}
    record SubmissionView(long id, String originalName, long fileSize, LocalDateTime createdAt) {}
    record AttachmentView(long id, String originalName, long fileSize, LocalDateTime createdAt) {}
    record RecordView(long id, long projectId, long authorId, String authorName, String title, String content,
                      LocalDateTime recordedAt, LocalDateTime createdAt, List<AttachmentView> attachments) {}
    record OutcomeView(long id, long projectId, String title, String category, String summary, long submitterId,
                       String submitterName, String status, Long reviewerId, LocalDateTime reviewedAt,
                       String reason, LocalDateTime archivedAt, LocalDateTime createdAt,
                       List<AttachmentView> attachments) {}
    record CheckinCode(String code, LocalDateTime expiresAt) {}
    record ShowcaseView(long id, long projectId, String projectTitle, String mode, Long collegeId,
                        String collegeName, String title, String category, String summary, String submitterName,
                        String status, LocalDateTime archivedAt, LocalDateTime createdAt,
                        List<AttachmentView> attachments) {}
    record ParticipantView(long id, long projectId, long studentId, String studentName, String status,
                           LocalDateTime createdAt, LocalDateTime checkedAt, Long submissionId, String content,
                           LocalDateTime submittedAt, String reason, LocalDateTime reviewedAt,
                           BigDecimal awardedHours, String certificateNo, LocalDateTime issuedAt,
                           List<SubmissionView> attachments) {}
    record View(@JsonUnwrapped Project project, List<ParticipantView> participants,
                List<PracticeExtMapper.ProjectUnit> units, List<RecordView> records,
                List<OutcomeView> outcomes, List<Timeline> timeline, List<AttachmentView> attachments) {}

    private static final Set<String> FILE_TYPES = Set.of("PNG", "JPEG", "PDF", "DOCX", "XLSX");

    private final PracticeMapper mapper;
    private final PracticeExtMapper ext;
    private final ModuleAccess access;
    private final UserFileService files;
    private final PracticeImportMapper imports;
    private final NotificationService notifications;

    PracticeService(PracticeMapper mapper, PracticeExtMapper ext, ModuleAccess access, UserFileService files,
                    PracticeImportMapper imports, NotificationService notifications) {
        this.mapper = mapper;
        this.ext = ext;
        this.access = access;
        this.files = files;
        this.imports = imports;
        this.notifications = notifications;
    }

    @Override public String id() { return "practice"; }
    @Override public boolean visibleTo(Access actor) { return true; }

    @Override
    @Transactional(readOnly = true)
    public Summary summarize(Access actor, List<Long> orgIds) {
        if (student(actor)) {
            Summary current = mapper.studentSummary(actor.userId(), actor.orgId(), LocalDateTime.now());
            return new Summary(current.pending(), current.validHours().add(imports.externalHoursTotal(actor.userId())),
                    current.certificates());
        }
        return Summary.staff(mapper.pendingWork(orgIds, actor.userId(), access.canReview(actor)));
    }

    @Transactional(readOnly = true)
    List<View> list(Access actor) {
        Long self = student(actor) ? actor.userId() : null;
        var visibleOrgIds = access.visible(actor);
        var projects = mapper.projects(visibleOrgIds, self);
        if (projects.isEmpty()) return List.of();
        var ids = projects.stream().map(Project::id).toList();
        var rows = mapper.participants(ids, self, visibleOrgIds);
        var submissionIds = rows.stream().map(Participant::submissionId).filter(Objects::nonNull).toList();
        var attachments = submissionIds.isEmpty() ? List.<PracticeMapper.SubmissionFile>of()
                : mapper.submissionFiles(submissionIds);
        var filesBySubmission = attachments.stream().collect(Collectors.groupingBy(
                PracticeMapper.SubmissionFile::bizId));
        var grouped = rows.stream().map(row -> new ParticipantView(row.id(), row.projectId(), row.studentId(),
                row.studentName(), row.status(), row.createdAt(), row.checkedAt(), row.submissionId(), row.content(),
                row.submittedAt(), row.reason(), row.reviewedAt(), row.awardedHours(), row.certificateNo(),
                row.issuedAt(), filesBySubmission.getOrDefault(row.submissionId(), List.of()).stream()
                        .map(f -> new SubmissionView(f.id(), f.originalName(), f.fileSize(), f.createdAt())).toList()))
                .collect(Collectors.groupingBy(ParticipantView::projectId));

        var units = ext.units(ids).stream().collect(Collectors.groupingBy(PracticeExtMapper.ProjectUnit::projectId));
        var timeline = ext.timeline(ids).stream().collect(Collectors.groupingBy(Timeline::projectId));
        var recordFiles = byBiz(ext.files("PRACTICE_RECORD", ids));
        var outcomeFiles = byBiz(ext.files("PRACTICE_OUTCOME", ids));
        var projectFiles = byBiz(ext.files("PRACTICE_PROJECT", ids));
        var records = ext.records(ids).stream().map(row -> new RecordView(row.id(), row.projectId(), row.authorId(),
                        row.authorName(), row.title(), row.content(), row.recordedAt(), row.createdAt(),
                        recordFiles.getOrDefault(row.id(), List.of())))
                .collect(Collectors.groupingBy(RecordView::projectId));
        var outcomes = ext.outcomes(ids).stream()
                .filter(row -> self == null || "APPROVED".equals(row.status()) || "ARCHIVED".equals(row.status()))
                .map(row -> new OutcomeView(row.id(), row.projectId(), row.title(), row.category(), row.summary(),
                        row.submitterId(), row.submitterName(), row.status(), row.reviewerId(), row.reviewedAt(),
                        row.reason(), row.archivedAt(), row.createdAt(), outcomeFiles.getOrDefault(row.id(), List.of())))
                .collect(Collectors.groupingBy(OutcomeView::projectId));
        return projects.stream().map(p -> new View(p, grouped.getOrDefault(p.id(), List.of()),
                units.getOrDefault(p.id(), List.of()), records.getOrDefault(p.id(), List.of()),
                outcomes.getOrDefault(p.id(), List.of()), timeline.getOrDefault(p.id(), List.of()),
                projectFiles.getOrDefault(p.id(), List.of()))).toList();
    }

    private static Map<Long, List<AttachmentView>> byBiz(List<PracticeMapper.SubmissionFile> files) {
        return files.stream().collect(Collectors.groupingBy(PracticeMapper.SubmissionFile::bizId,
                Collectors.mapping(f -> new AttachmentView(f.id(), f.originalName(), f.fileSize(), f.createdAt()),
                        Collectors.toList())));
    }

    Created save(Access actor, Long id, Input input) {
        access.staff(actor, input.classId());
        long range = input.scopeOrgId() == null ? input.classId() : input.scopeOrgId();
        access.requireConfiguredScope(actor, range);
        if (!access.includes(range, input.classId())) throw bad("开放范围必须包含项目所属班级");
        if (!input.endsAt().withNano(0).isAfter(input.startsAt().withNano(0))) {
            throw bad("结束时间必须晚于开始时间");
        }
        String mode = input.mode() == null || input.mode().isBlank() ? "OFFLINE" : input.mode();
        long leaderId = input.leaderId() == null ? actor.userId() : input.leaderId();
        check(ext.leaderEligible(leaderId) > 0, "项目负责人须为在职教师或管理员");
        String requirement = input.requirement() == null || input.requirement().isBlank()
                ? null : input.requirement().strip();
        List<String> allowed = normalizeTypes(input.allowedTypes());
        String allowedTypes = allowed.isEmpty() ? null : String.join(",", allowed);
        boolean issueCertificate = input.issueCertificate() == null || input.issueCertificate();
        List<Long> unitIds = normalizeUnits(actor, input.unitIds());
        if (id == null) {
            mapper.create(input, range, actor.userId(), leaderId, requirement, allowedTypes, issueCertificate, mode);
            id = mapper.insertedId();
            replaceUnits(id, unitIds);
            ext.addTimeline(id, actor.userId(), "创建项目草稿", input.title());
        } else {
            Project p = required(mapper.lock(id));
            allow(p.classId() == input.classId() && p.creatorId() == actor.userId());
            editable(p);
            mapper.update(id, input, range, leaderId, requirement, allowedTypes, issueCertificate, mode);
            replaceUnits(id, unitIds);
            ext.addTimeline(id, actor.userId(), "修改项目草稿", input.title());
        }
        access.audit(actor, "PRACTICE_SAVED", "PROJECT", id, range);
        return new Created(id);
    }

    private static List<String> normalizeTypes(List<String> allowedTypes) {
        if (allowedTypes == null) return List.of();
        var result = new LinkedHashSet<String>();
        for (String type : allowedTypes) {
            if (type == null || type.isBlank()) continue;
            String normalized = type.strip().toUpperCase();
            if (!FILE_TYPES.contains(normalized)) throw bad("允许的材料类型仅支持 PNG、JPEG、PDF、DOCX、XLSX");
            result.add(normalized);
        }
        return List.copyOf(result);
    }

    private List<Long> normalizeUnits(Access actor, List<Long> unitIds) {
        if (unitIds == null) return List.of();
        var result = unitIds.stream().filter(Objects::nonNull).distinct().toList();
        for (Long unit : result) access.requireConfiguredScope(actor, unit);
        return result;
    }

    private void replaceUnits(long projectId, List<Long> unitIds) {
        ext.clearUnits(projectId);
        if (!unitIds.isEmpty()) ext.insertUnits(projectId, unitIds);
    }

    private void editable(Project p) {
        check("DRAFT".equals(p.status()) || "REJECTED".equals(p.status()), "仅草稿或驳回项目可编辑或提交");
    }

    // 项目是串行化边界。先锁项目，再处理所属参与记录，避免归档与学生提交、重复审核互相穿插。
    private Project managed(Access actor, long id) {
        Project p = required(mapper.lock(id));
        access.projectStaff(actor, p.scopeOrgId());
        return p;
    }

    private void requireManager(Access actor, Project p) {
        allow(actor.userId() == p.creatorId()
                || (p.leaderId() != null && p.leaderId() == actor.userId())
                || access.canReview(actor));
    }

    void submit(Access actor, long id) {
        Project p = managed(actor, id);
        allow(p.creatorId() == actor.userId());
        editable(p);
        check(p.endsAt().isAfter(LocalDateTime.now()), "活动已结束，请先修改时间");
        mapper.transition(id, "PENDING", null);
        ext.addTimeline(id, actor.userId(), "提交审批", null);
        access.audit(actor, "PRACTICE_SUBMITTED", "PROJECT", id, p.scopeOrgId());
    }

    void review(Access actor, long id, Decision decision) {
        Project p = managed(actor, id);
        access.reviewScope(actor, p.scopeOrgId());
        access.reviewer(actor, p.creatorId());
        check("PENDING".equals(p.status()), "项目不在待审核状态");
        if (decision.approved()) check(p.endsAt().isAfter(LocalDateTime.now()), "活动已结束，请驳回调整时间");
        String status = decision.approved() ? "PUBLISHED" : "REJECTED";
        mapper.transition(id, status, decision.comment());
        ext.addTimeline(id, actor.userId(), decision.approved() ? "审核通过" : "审核驳回", decision.comment());
        access.audit(actor, "PRACTICE_" + status, "PROJECT", id, p.scopeOrgId());
        String outcome = decision.approved() ? "审核通过" : "需要修改";
        String detail = decision.approved() ? "" : "，原因：" + decision.comment();
        notifications.send(p.creatorId(), "PRACTICE", "实践项目" + outcome,
                p.title() + detail, "PROJECT", id);
    }

    void archive(Access actor, long id) {
        Project p = managed(actor, id);
        access.requireConfiguredScope(actor, p.scopeOrgId());
        check("PUBLISHED".equals(p.status()), "只有已发布项目可归档");
        check(mapper.pending(id) == 0, "请先处理待审核成果");
        mapper.transition(id, "ARCHIVED", null);
        ext.addTimeline(id, actor.userId(), "归档项目", null);
        access.audit(actor, "PRACTICE_ARCHIVED", "PROJECT", id, p.scopeOrgId());
    }

    void cancel(Access actor, long id, String reason) {
        String detail = requireReason(reason, "请填写取消原因");
        Project p = managed(actor, id);
        allow(actor.userId() == p.creatorId() || access.canReview(actor));
        check(Set.of("DRAFT", "PENDING", "REJECTED", "PUBLISHED").contains(p.status()), "当前状态不能取消项目");
        mapper.transition(id, "CANCELLED", detail);
        ext.addTimeline(id, actor.userId(), "取消项目", detail);
        access.audit(actor, "PRACTICE_CANCELLED", "PROJECT", id, p.scopeOrgId());
        if (actor.userId() != p.creatorId()) {
            notifications.send(p.creatorId(), "PRACTICE", "实践项目已取消", p.title() + "：" + detail, "PROJECT", id);
        }
    }

    void terminate(Access actor, long id, String reason) {
        String detail = requireReason(reason, "请填写终止原因");
        Project p = managed(actor, id);
        allow(actor.userId() == p.creatorId() || access.canReview(actor));
        check("PUBLISHED".equals(p.status()), "只有已发布项目可终止");
        mapper.transition(id, "TERMINATED", detail);
        ext.addTimeline(id, actor.userId(), "终止项目", detail);
        access.audit(actor, "PRACTICE_TERMINATED", "PROJECT", id, p.scopeOrgId());
    }

    private static String requireReason(String reason, String message) {
        if (reason == null || reason.isBlank()) throw bad(message);
        String value = reason.strip();
        if (value.length() > 500) throw bad("原因不能超过 500 个字符");
        return value;
    }

    private Project available(Access actor, long id) {
        Project p = required(mapper.lock(id));
        access.inSchool(actor);
        boolean inRange = access.includes(p.scopeOrgId(), actor.orgId()) || ext.unitCovers(id, actor.orgId()) > 0;
        allow(inRange && actor.userId() != p.creatorId());
        // 不向学生透露草稿、驳回和待审项目的状态。
        return required("PUBLISHED".equals(p.status()) ? p : null);
    }

    void signup(Access actor, long id) {
        Project p = available(actor, id);
        check(LocalDateTime.now().isBefore(p.endsAt()), "活动已结束");
        check(mapper.entry(id, actor.userId()) == null, "已经报名，请勿重复提交");
        mapper.signup(id, actor.userId(), actor.orgId());
        access.audit(actor, "PRACTICE_SIGNED", "PROJECT", id);
        notifications.send(p.creatorId(), "PRACTICE", "有学生报名实践项目",
                p.title() + "：" + actor.identity().realName() + " 已报名。", "PROJECT", id);
    }

    void checkin(Access actor, long id, Long target) {
        Project p = target == null ? available(actor, id) : managed(actor, id);
        long studentId = target == null ? actor.userId() : target;
        check("PUBLISHED".equals(p.status()), "仅已发布项目可签到");
        check(!"ONLINE".equals(p.mode()), "线上项目无需签到，报名后直接提交成果");
        var now = LocalDateTime.now();
        check(!now.isBefore(p.startsAt()), "活动尚未开始");
        if (target == null) check(now.isBefore(p.endsAt()), "活动已结束，请联系教师补录");
        else allow(actor.userId() != studentId);
        var entry = required(mapper.entry(id, studentId));
        if (target != null) allow(access.visible(actor).contains(entry.studentOrgId()));
        check("SIGNED".equals(entry.status()), "仅未签到的报名记录可签到");
        mapper.changeEntry(entry.id(), "CHECKED");
        access.audit(actor, "PRACTICE_CHECKED", "PARTICIPANT", entry.id(), entry.studentOrgId());
    }

    /** 学生扫描活动签到二维码（携带签到码）签到。 */
    void checkinByCode(Access actor, String code) {
        if (code == null || code.isBlank()) throw bad("请输入签到码");
        String normalized = code.strip().toUpperCase();
        Project found = mapper.byCode(normalized);
        if (found == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "签到码无效或已失效");
        Project p = required(mapper.lock(found.id()));
        access.inSchool(actor);
        check("PUBLISHED".equals(p.status()), "仅已发布项目可签到");
        check(!"ONLINE".equals(p.mode()), "线上项目无需签到，报名后直接提交成果");
        check(access.includes(p.scopeOrgId(), actor.orgId()) || ext.unitCovers(p.id(), actor.orgId()) > 0,
                "该项目不在你的参与范围内");
        var now = LocalDateTime.now();
        check(p.checkinCodeExpiresAt() != null && now.isBefore(p.checkinCodeExpiresAt()),
                "签到码已过期，请联系教师重新生成");
        check(!now.isBefore(p.startsAt()) && now.isBefore(p.endsAt()), "不在活动签到时间内");
        var entry = required(mapper.entry(p.id(), actor.userId()));
        check("SIGNED".equals(entry.status()), "仅未签到的报名记录可签到");
        mapper.changeEntry(entry.id(), "CHECKED");
        access.audit(actor, "PRACTICE_CHECKED", "PARTICIPANT", entry.id(), entry.studentOrgId());
    }

    /** 生成或复用当前有效的活动签到码；教师/管理员打开二维码页时调用。 */
    CheckinCode ensureCheckinCode(Access actor, long id) {
        Project p = managed(actor, id);
        requireManager(actor, p);
        access.requireConfiguredScope(actor, p.scopeOrgId());
        check("PUBLISHED".equals(p.status()), "仅已发布项目可生成签到码");
        check(!"ONLINE".equals(p.mode()), "线上项目无需签到");
        var now = LocalDateTime.now();
        String code = p.checkinCode();
        LocalDateTime expires = p.checkinCodeExpiresAt();
        if (code == null || expires == null || !now.isBefore(expires)) {
            code = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
            expires = now.plusHours(24);
            if (expires.isAfter(p.endsAt())) expires = p.endsAt();
            check(expires.isAfter(now), "活动已结束，无法生成签到码");
            mapper.setCheckinCode(id, code, expires);
            ext.addTimeline(id, actor.userId(), "生成签到码", "有效期至 " + expires.toString().replace('T', ' '));
            access.audit(actor, "PRACTICE_CHECKIN_CODE", "PROJECT", id, p.scopeOrgId());
        }
        return new CheckinCode(code, expires);
    }

    void addProjectFiles(Access actor, long id, List<MultipartFile> attachments) {
        Project p = managed(actor, id);
        requireManager(actor, p);
        check(!Set.of("CANCELLED", "TERMINATED").contains(p.status()), "项目已取消或终止，不能上传附件");
        var uploads = clean(attachments);
        validateAttachmentLimit(uploads);
        for (MultipartFile file : uploads) files.uploadForBusiness(actor, "PRACTICE_PROJECT", id, file);
        access.audit(actor, "PRACTICE_FILE_UPLOADED", "PROJECT", id, p.scopeOrgId());
    }

    void addRecord(Access actor, long id, String title, String content, LocalDateTime recordedAt,
                   List<MultipartFile> attachments) {
        Project p = managed(actor, id);
        requireManager(actor, p);
        check(!Set.of("ARCHIVED", "CANCELLED", "TERMINATED").contains(p.status()), "已归档或关闭的项目不能继续添加过程记录");
        if (title == null || title.isBlank() || title.strip().length() > 120) throw bad("记录标题不能为空且不能超过 120 个字符");
        if (content == null || content.isBlank() || content.length() > 5000) throw bad("记录内容不能为空且不能超过 5000 个字符");
        var uploads = clean(attachments);
        validateAttachmentLimit(uploads);
        LocalDateTime when = recordedAt == null ? LocalDateTime.now() : recordedAt;
        ext.insertRecord(id, actor.userId(), title.strip(), content.strip(), when);
        long recordId = ext.insertedId();
        for (MultipartFile file : uploads) files.uploadForBusiness(actor, "PRACTICE_RECORD", recordId, file);
        ext.addTimeline(id, actor.userId(), "添加过程记录", title.strip());
        access.audit(actor, "PRACTICE_RECORD_ADDED", "PROJECT", id, p.scopeOrgId());
    }

    void submitOutcome(Access actor, long id, String title, String category, String summary,
                       List<MultipartFile> attachments) {
        Project p = managed(actor, id);
        requireManager(actor, p);
        check("PUBLISHED".equals(p.status()) || "ARCHIVED".equals(p.status()), "仅已发布或已归档项目可提交正式成果");
        if (title == null || title.isBlank() || title.strip().length() > 120) throw bad("成果名称不能为空且不能超过 120 个字符");
        if (category == null || category.isBlank() || category.strip().length() > 32) throw bad("请选择成果类别");
        if (summary == null || summary.isBlank() || summary.strip().length() > 1000) throw bad("成果简介不能为空且不能超过 1000 个字符");
        var uploads = clean(attachments);
        validateAttachmentLimit(uploads);
        ext.insertOutcome(id, title.strip(), category.strip(), summary.strip(), actor.userId());
        long outcomeId = ext.insertedId();
        for (MultipartFile file : uploads) files.uploadForBusiness(actor, "PRACTICE_OUTCOME", outcomeId, file);
        ext.addTimeline(id, actor.userId(), "提交正式成果", title.strip());
        access.audit(actor, "PRACTICE_OUTCOME_SUBMITTED", "OUTCOME", outcomeId, p.scopeOrgId());
    }

    void reviewOutcome(Access actor, long id, long outcomeId, Decision decision) {
        Project p = managed(actor, id);
        access.reviewScope(actor, p.scopeOrgId());
        OutcomeRow outcome = required(ext.outcome(outcomeId));
        if (outcome.projectId() != id) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "正式成果不存在");
        allow(actor.userId() != outcome.submitterId());
        check("PENDING".equals(outcome.status()), "该正式成果不在待审核状态");
        String status = decision.approved() ? "APPROVED" : "REJECTED";
        check(ext.reviewOutcome(outcomeId, status, actor.userId(), decision.comment()) == 1, "成果状态已变化，请刷新");
        ext.addTimeline(id, actor.userId(), decision.approved() ? "正式成果审核通过" : "正式成果审核驳回",
                outcome.title() + (decision.approved() ? "" : "：" + decision.comment()));
        access.audit(actor, "PRACTICE_OUTCOME_" + status, "OUTCOME", outcomeId, p.scopeOrgId());
        String detail = decision.approved() ? "已审核通过，可在归档后公开展示。" : "，原因：" + decision.comment();
        notifications.send(outcome.submitterId(), "PRACTICE",
                decision.approved() ? "正式成果审核通过" : "正式成果需修改",
                p.title() + " · " + outcome.title() + detail, "PROJECT", id);
    }

    void archiveOutcome(Access actor, long id, long outcomeId) {
        Project p = managed(actor, id);
        access.reviewScope(actor, p.scopeOrgId());
        OutcomeRow outcome = required(ext.outcome(outcomeId));
        if (outcome.projectId() != id) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "正式成果不存在");
        check(ext.archiveOutcome(outcomeId) == 1, "仅审核通过的正式成果可归档");
        ext.addTimeline(id, actor.userId(), "正式成果归档", outcome.title());
        access.audit(actor, "PRACTICE_OUTCOME_ARCHIVED", "OUTCOME", outcomeId, p.scopeOrgId());
        notifications.send(outcome.submitterId(), "PRACTICE", "正式成果已归档",
                p.title() + " · " + outcome.title() + " 已归档并进入成果展示中心。", "PROJECT", id);
    }

    @Transactional(readOnly = true)
    List<ShowcaseView> showcase(Access actor, String keyword, Long collegeId) {
        String query = keyword == null || keyword.isBlank() ? null : keyword.strip();
        var rows = ext.showcase(query, collegeId);
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(PracticeExtMapper.ShowcaseOutcome::id).toList();
        var filesByOutcome = byBiz(ext.files("PRACTICE_OUTCOME", ids));
        return rows.stream().map(row -> new ShowcaseView(row.id(), row.projectId(), row.projectTitle(), row.mode(),
                row.collegeId(), row.collegeName(), row.title(), row.category(), row.summary(), row.submitterName(),
                row.status(), row.archivedAt(), row.createdAt(), filesByOutcome.getOrDefault(row.id(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    List<PracticeExtMapper.CollegeOption> showcaseColleges(Access actor) {
        return ext.showcaseColleges();
    }

    @Transactional(readOnly = true)
    List<PracticeExtMapper.Leader> leaders(Access actor) {
        allow(!student(actor));
        return ext.leaders(access.visible(actor));
    }

    private static List<MultipartFile> clean(List<MultipartFile> attachments) {
        if (attachments == null) return List.of();
        return attachments.stream().filter(a -> a != null && !a.isEmpty()).toList();
    }

    private static void validateAttachmentLimit(List<MultipartFile> uploads) {
        if (uploads.size() > 5) throw bad("每次最多上传 5 个附件");
        if (uploads.stream().mapToLong(MultipartFile::getSize).sum() > 25L * 1024 * 1024) {
            throw bad("附件总大小不能超过 25 MB");
        }
    }

    private static void checkAllowedTypes(Project project, List<MultipartFile> uploads) {
        if (project.allowedTypes() == null || project.allowedTypes().isBlank()) return;
        var allowed = Set.of(project.allowedTypes().split(","));
        for (MultipartFile file : uploads) {
            String name = file.getOriginalFilename();
            String ext = name == null || name.lastIndexOf('.') < 0 ? ""
                    : name.substring(name.lastIndexOf('.') + 1).toUpperCase();
            if (!allowed.contains(ext)) throw bad("本项目仅允许提交以下类型材料：" + project.allowedTypes());
        }
    }

    void submitResult(Access actor, long id, String content) {
        submitResult(actor, id, content, List.of());
    }

    void submitResult(Access actor, long id, String content, List<MultipartFile> attachments) {
        Project p = available(actor, id);
        var entry = required(mapper.entry(id, actor.userId()));
        boolean onlineReady = "ONLINE".equals(p.mode()) && "SIGNED".equals(entry.status());
        check("CHECKED".equals(entry.status()) || "REJECTED".equals(entry.status()) || onlineReady,
                "ONLINE".equals(p.mode()) ? "当前报名状态不能提交成果，或正在等待审核" : "请先签到，或等待审核结果");
        var uploads = clean(attachments);
        validateAttachmentLimit(uploads);
        checkAllowedTypes(p, uploads);
        mapper.submit(entry.id(), content.strip());
        long submissionId = mapper.insertedSubmissionId();
        for (MultipartFile attachment : uploads) {
            files.uploadForBusiness(actor, "PRACTICE_SUBMISSION", submissionId, attachment);
        }
        mapper.changeEntry(entry.id(), "SUBMITTED");
        access.audit(actor, "RESULT_SUBMITTED", "PARTICIPANT", entry.id());
        notifications.send(p.creatorId(), "PRACTICE", "有实践成果待审核",
                p.title() + "：" + actor.identity().realName() + " 已提交成果。", "PROJECT", id);
    }

    void reviewResult(Access actor, long id, long studentId, Decision decision) {
        Project p = managed(actor, id);
        allow(actor.userId() != studentId);
        check("PUBLISHED".equals(p.status()), "项目未发布或已经归档");
        var entry = required(mapper.entry(id, studentId));
        allow(access.visible(actor).contains(entry.studentOrgId()));
        check("SUBMITTED".equals(entry.status()), "没有待审核成果");
        check(mapper.review(entry.id(), actor.userId(), decision.comment()) == 1, "成果记录异常");
        String status = decision.approved() ? "PASSED" : "REJECTED";
        mapper.changeEntry(entry.id(), status);
        boolean issueCertificate = p.issueCertificate() == null || p.issueCertificate();
        // 发放、证书和留痕与审核同事务；唯一主键是业务重放的最后一道保护。
        if (decision.approved()) mapper.award(entry.id(), p.hours(), issueCertificate);
        access.audit(actor, "RESULT_" + status, "PARTICIPANT", entry.id(), entry.studentOrgId());
        String outcome = decision.approved() ? "成果审核通过" : "实践成果需重交";
        String detail = decision.approved()
                ? "，已登记 " + p.hours() + " 小时" + (issueCertificate ? "。" : "（本项目不发放证书）。")
                : "，原因：" + decision.comment();
        notifications.send(studentId, "PRACTICE", outcome, p.title() + detail, "PROJECT", id);
    }
}