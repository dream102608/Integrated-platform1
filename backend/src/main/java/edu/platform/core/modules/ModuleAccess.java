package edu.platform.core.modules;

import edu.platform.core.auth.Access;
import edu.platform.core.org.OrgScope;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** 两个方向使用相同的身份和组织规则。项目/课程状态与业务 SQL 留在各自模块。 */
@Service
public class ModuleAccess {
    public record Created(long id) {}
    public record Decision(@NotNull Boolean approved, @Size(max = 500) String reason) {
        public String comment() {
            if (!approved && (reason == null || reason.isBlank())) throw bad("驳回时请说明原因");
            return approved ? null : reason.strip();
        }
    }

    private final OrgScope scope;
    private final ModuleMapper mapper;

    ModuleAccess(OrgScope scope, ModuleMapper mapper) {
        this.scope = scope;
        this.mapper = mapper;
    }

    public static boolean student(Access actor) {
        return "STUDENT".equals(actor.roleCode());
    }

    public List<Long> visible(Access actor) {
        return scope.ids(actor);
    }

    public boolean canReview(Access actor) {
        return scope.isAdmin(actor);
    }

    public long staff(Access actor, long classId) {
        allow(scope.isAdmin(actor) || "TEACHER".equals(actor.roleCode()));
        scope.requireVisible(actor, classId);
        Long school = mapper.classSchool(classId);
        if (school == null) throw bad("请选择有效班级");
        return school;
    }

    /** Staff may manage a project when its range includes their authorization, or the range is beneath it. */
    public void projectStaff(Access actor, long scopeOrgId) {
        allow(scope.isAdmin(actor) || "TEACHER".equals(actor.roleCode()));
        allow(mapper.scopeContains(scopeOrgId, actor.orgId()) == 1 || scope.ids(actor).contains(scopeOrgId));
    }

    /** Project approval belongs to an administrator explicitly authorized at the selected range. */
    public void reviewScope(Access actor, long scopeOrgId) {
        scope.requireAdmin(actor);
        scope.requireVisible(actor, scopeOrgId);
        allow(mapper.activeOrg(scopeOrgId) == 1);
    }

    public boolean includes(long scopeOrgId, long orgId) {
        return mapper.scopeContains(scopeOrgId, orgId) == 1;
    }

    public void requireConfiguredScope(Access actor, long scopeOrgId) {
        scope.requireVisible(actor, scopeOrgId);
        allow(mapper.activeOrg(scopeOrgId) == 1);
    }

    public long inSchool(Access actor) {
        allow(student(actor));
        Long school = mapper.studentSchool(actor.userId(), actor.orgId());
        if (school == null || !school.equals(mapper.classSchool(actor.orgId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅当前班级在校学生可参加");
        }
        return school;
    }

    public void reviewer(Access actor, long creatorId) {
        scope.requireAdmin(actor);
        allow(actor.userId() != creatorId);
    }

    public void audit(Access actor, String action, String type, long target) {
        mapper.audit(actor.userId(), action, type, target, actor.orgId());
    }

    public void audit(Access actor, String action, String type, long target, long scopeOrgId) {
        mapper.audit(actor.userId(), action, type, target, scopeOrgId);
    }

    public static void allow(boolean allowed) {
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前身份无权操作此记录");
    }

    public static void check(boolean valid, String message) {
        if (!valid) throw new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    public static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public static <T> T required(T value) {
        if (value == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在或尚未开放");
        return value;
    }
}
