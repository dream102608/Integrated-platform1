package edu.platform.modules.practice;

import static edu.platform.core.modules.ModuleAccess.*;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import edu.platform.core.auth.Access;
import edu.platform.core.modules.ModuleAccess;
import edu.platform.core.modules.ModuleEntry;
import edu.platform.modules.practice.PracticeMapper.Participant;
import edu.platform.modules.practice.PracticeMapper.Project;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class PracticeService implements ModuleEntry {
    record Input(@Positive long classId, @NotBlank @Size(max=100) String title,
                 @NotBlank @Size(max=2000) String description,
                 @NotNull @Positive @Digits(integer=4, fraction=2) BigDecimal hours,
                 @NotNull LocalDateTime startsAt, @NotNull LocalDateTime endsAt) {}
    record View(@JsonUnwrapped Project project, List<Participant> participants) {}

    private final PracticeMapper mapper;
    private final ModuleAccess access;

    PracticeService(PracticeMapper mapper, ModuleAccess access) {
        this.mapper = mapper;
        this.access = access;
    }

    @Override public String id() { return "practice"; }
    @Override public boolean visibleTo(Access actor) { return true; }

    @Override
    @Transactional(readOnly = true)
    public Summary summarize(Access actor, List<Long> orgIds) {
        if (student(actor)) {
            return mapper.studentSummary(actor.userId(), actor.orgId(), LocalDateTime.now());
        }
        return Summary.staff(mapper.pendingWork(orgIds, actor.userId(), access.canReview(actor)));
    }

    @Transactional(readOnly = true)
    List<View> list(Access actor) {
        Long self = student(actor) ? actor.userId() : null;
        var projects = mapper.projects(access.visible(actor), self);
        if (projects.isEmpty()) return List.of();
        var grouped = mapper.participants(projects.stream().map(Project::id).toList(), self)
                .stream().collect(Collectors.groupingBy(Participant::projectId));
        return projects.stream().map(p -> new View(p, grouped.getOrDefault(p.id(), List.of()))).toList();
    }

    Created save(Access actor, Long id, Input input) {
        access.staff(actor, input.classId());
        if (!input.endsAt().withNano(0).isAfter(input.startsAt().withNano(0))) {
            throw bad("结束时间必须晚于开始时间");
        }
        if (id == null) {
            mapper.create(input, actor.userId());
            id = mapper.insertedId();
        } else {
            Project p = required(mapper.lock(id));
            allow(p.classId() == input.classId() && p.creatorId() == actor.userId());
            editable(p);
            mapper.update(id, input);
        }
        access.audit(actor, "PRACTICE_SAVED", "PROJECT", id);
        return new Created(id);
    }

    private void editable(Project p) {
        check("DRAFT".equals(p.status()) || "REJECTED".equals(p.status()), "仅草稿或驳回项目可编辑或提交");
    }

    // 项目是串行化边界。先锁项目，再处理所属参与记录，避免归档与学生提交、重复审核互相穿插。
    private Project managed(Access actor, long id) {
        Project p = required(mapper.lock(id));
        access.staff(actor, p.classId());
        return p;
    }

    void submit(Access actor, long id) {
        Project p = managed(actor, id);
        allow(p.creatorId() == actor.userId());
        editable(p);
        check(p.endsAt().isAfter(LocalDateTime.now()), "活动已结束，请先修改时间");
        mapper.transition(id, "PENDING", null);
        access.audit(actor, "PRACTICE_SUBMITTED", "PROJECT", id);
    }

    void review(Access actor, long id, Decision decision) {
        Project p = managed(actor, id);
        access.reviewer(actor, p.creatorId());
        check("PENDING".equals(p.status()), "项目不在待审核状态");
        if (decision.approved()) check(p.endsAt().isAfter(LocalDateTime.now()), "活动已结束，请驳回调整时间");
        String status = decision.approved() ? "PUBLISHED" : "REJECTED";
        mapper.transition(id, status, decision.comment());
        access.audit(actor, "PRACTICE_" + status, "PROJECT", id);
    }

    void archive(Access actor, long id) {
        Project p = managed(actor, id);
        check("PUBLISHED".equals(p.status()), "只有已发布项目可归档");
        check(mapper.pending(id) == 0, "请先处理待审核成果");
        mapper.transition(id, "ARCHIVED", null);
        access.audit(actor, "PRACTICE_ARCHIVED", "PROJECT", id);
    }

    private Project available(Access actor, long id) {
        Project p = required(mapper.lock(id));
        access.inSchool(actor);
        allow(actor.orgId() == p.classId() && actor.userId() != p.creatorId());
        // 不向学生透露草稿、驳回和待审项目的状态。
        return required("PUBLISHED".equals(p.status()) ? p : null);
    }

    void signup(Access actor, long id) {
        Project p = available(actor, id);
        check(LocalDateTime.now().isBefore(p.endsAt()), "活动已结束");
        check(mapper.entry(id, actor.userId()) == null, "已经报名，请勿重复提交");
        mapper.signup(id, actor.userId());
        access.audit(actor, "PRACTICE_SIGNED", "PROJECT", id);
    }

    void checkin(Access actor, long id, Long target) {
        Project p = target == null ? available(actor, id) : managed(actor, id);
        long studentId = target == null ? actor.userId() : target;
        check("PUBLISHED".equals(p.status()), "仅已发布项目可签到");
        var now = LocalDateTime.now();
        check(!now.isBefore(p.startsAt()), "活动尚未开始");
        if (target == null) check(now.isBefore(p.endsAt()), "活动已结束，请联系教师补录");
        else allow(actor.userId() != studentId);
        var entry = required(mapper.entry(id, studentId));
        check("SIGNED".equals(entry.status()), "仅未签到的报名记录可签到");
        mapper.changeEntry(entry.id(), "CHECKED");
        access.audit(actor, "PRACTICE_CHECKED", "PARTICIPANT", entry.id());
    }

    void submitResult(Access actor, long id, String content) {
        available(actor, id);
        var entry = required(mapper.entry(id, actor.userId()));
        check("CHECKED".equals(entry.status()) || "REJECTED".equals(entry.status()), "请先签到，或等待审核结果");
        mapper.submit(entry.id(), content.strip());
        mapper.changeEntry(entry.id(), "SUBMITTED");
        access.audit(actor, "RESULT_SUBMITTED", "PARTICIPANT", entry.id());
    }

    void reviewResult(Access actor, long id, long studentId, Decision decision) {
        Project p = managed(actor, id);
        allow(actor.userId() != studentId);
        check("PUBLISHED".equals(p.status()), "项目未发布或已经归档");
        var entry = required(mapper.entry(id, studentId));
        check("SUBMITTED".equals(entry.status()), "没有待审核成果");
        check(mapper.review(entry.id(), actor.userId(), decision.comment()) == 1, "成果记录异常");
        String status = decision.approved() ? "PASSED" : "REJECTED";
        mapper.changeEntry(entry.id(), status);
        // 发放、证书和留痕与审核同事务；唯一主键是业务重放的最后一道保护。
        if (decision.approved()) mapper.award(entry.id(), p.hours());
        access.audit(actor, "RESULT_" + status, "PARTICIPANT", entry.id());
    }
}
