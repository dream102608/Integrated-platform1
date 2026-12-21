package edu.platform.modules.practice;

import static edu.platform.core.modules.ModuleAccess.*;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import edu.platform.core.auth.Access;
import edu.platform.core.file.UserFileService;
import edu.platform.core.modules.ModuleAccess;
import edu.platform.core.modules.ModuleEntry;
import edu.platform.core.notification.NotificationService;
import edu.platform.modules.practice.PracticeMapper.Participant;
import edu.platform.modules.practice.PracticeMapper.Project;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
class PracticeService implements ModuleEntry {
    record Input(@Positive long classId, Long scopeOrgId, @NotBlank @Size(max=100) String title,
                 @NotBlank @Size(max=2000) String description,
                 @Pattern(regexp = "OFFLINE|ONLINE") String mode,
                 @NotNull @Positive @Digits(integer=4, fraction=2) BigDecimal hours,
                 @NotNull LocalDateTime startsAt, @NotNull LocalDateTime endsAt) {}
    record SubmissionView(long id, String originalName, long fileSize, LocalDateTime createdAt) {}
    record ParticipantView(long id, long projectId, long studentId, String studentName, String status,
                           LocalDateTime createdAt, LocalDateTime checkedAt, Long submissionId, String content,
                           LocalDateTime submittedAt, String reason, LocalDateTime reviewedAt,
                           BigDecimal awardedHours, String certificateNo, LocalDateTime issuedAt,
                           List<SubmissionView> attachments) {}
    record View(@JsonUnwrapped Project project, List<ParticipantView> participants) {}

    private final PracticeMapper mapper;
    private final ModuleAccess access;
    private final UserFileService files;
    private final PracticeImportMapper imports;
    private final NotificationService notifications;

    PracticeService(PracticeMapper mapper, ModuleAccess access, UserFileService files, PracticeImportMapper imports,
                    NotificationService notifications) {
        this.mapper = mapper;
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
        var rows = mapper.participants(projects.stream().map(Project::id).toList(), self, visibleOrgIds);
        var submissionIds = rows.stream().map(Participant::submissionId).filter(java.util.Objects::nonNull).toList();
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
        return projects.stream().map(p -> new View(p, grouped.getOrDefault(p.id(), List.of()))).toList();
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
        if (id == null) {
            mapper.create(input, range, actor.userId(), mode);
            id = mapper.insertedId();
        } else {
            Project p = required(mapper.lock(id));
            allow(p.classId() == input.classId() && p.creatorId() == actor.userId());
            editable(p);
            mapper.update(id, input, range, mode);
        }
        access.audit(actor, "PRACTICE_SAVED", "PROJECT", id, range);
        return new Created(id);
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

    void submit(Access actor, long id) {
        Project p = managed(actor, id);
        allow(p.creatorId() == actor.userId());
        editable(p);
        check(p.endsAt().isAfter(LocalDateTime.now()), "活动已结束，请先修改时间");
        mapper.transition(id, "PENDING", null);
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
        access.audit(actor, "PRACTICE_ARCHIVED", "PROJECT", id, p.scopeOrgId());
    }

    private Project available(Access actor, long id) {
        Project p = required(mapper.lock(id));
        access.inSchool(actor);
        allow(access.includes(p.scopeOrgId(), actor.orgId()) && actor.userId() != p.creatorId());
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

    void submitResult(Access actor, long id, String content) {
        submitResult(actor, id, content, List.of());
    }

    void submitResult(Access actor, long id, String content, List<MultipartFile> attachments) {
        Project p = available(actor, id);
        var entry = required(mapper.entry(id, actor.userId()));
        boolean onlineReady = "ONLINE".equals(p.mode()) && "SIGNED".equals(entry.status());
        check("CHECKED".equals(entry.status()) || "REJECTED".equals(entry.status()) || onlineReady,
                "ONLINE".equals(p.mode()) ? "当前报名状态不能提交成果，或正在等待审核" : "请先签到，或等待审核结果");
        if (attachments == null) attachments = List.of();
        if (attachments.size() > 5) throw bad("每次成果最多上传 5 个附件");
        if (attachments.stream().filter(java.util.Objects::nonNull).mapToLong(MultipartFile::getSize).sum()
                > 25L * 1024 * 1024) throw bad("本次成果附件总大小不能超过 25 MB");
        mapper.submit(entry.id(), content.strip());
        long submissionId = mapper.insertedSubmissionId();
        for (MultipartFile attachment : attachments) {
            if (attachment != null && !attachment.isEmpty()) {
                files.uploadForBusiness(actor, "PRACTICE_SUBMISSION", submissionId, attachment);
            }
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
        // 发放、证书和留痕与审核同事务；唯一主键是业务重放的最后一道保护。
        if (decision.approved()) mapper.award(entry.id(), p.hours());
        access.audit(actor, "RESULT_" + status, "PARTICIPANT", entry.id(), entry.studentOrgId());
        String outcome = decision.approved() ? "成果审核通过" : "实践成果需重交";
        String detail = decision.approved() ? "，已登记 " + p.hours() + " 小时。" : "，原因：" + decision.comment();
        notifications.send(studentId, "PRACTICE", outcome, p.title() + detail, "PROJECT", id);
    }
}
