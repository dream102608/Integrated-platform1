package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.file.BusinessFileAccess;
import edu.platform.core.modules.ModuleAccess;
import org.springframework.stereotype.Component;

/** 正式成果附件：提交人与管理端可读取草稿/驳回材料，审核通过或归档后向可见范围公开。 */
@Component
class PracticeOutcomeFileAccess implements BusinessFileAccess {
    private final PracticeExtMapper ext;
    private final ModuleAccess access;

    PracticeOutcomeFileAccess(PracticeExtMapper ext, ModuleAccess access) {
        this.ext = ext;
        this.access = access;
    }

    @Override public String businessType() { return "PRACTICE_OUTCOME"; }

    @Override
    public void requireUpload(Access actor, long outcomeId) {
        var scope = ModuleAccess.required(ext.outcomeScope(outcomeId));
        ModuleAccess.allow(!ModuleAccess.student(actor));
        access.projectStaff(actor, scope.scopeOrgId());
        ModuleAccess.allow(actor.userId() == scope.submitterId() || actor.userId() == scope.creatorId()
                || (scope.leaderId() != null && scope.leaderId() == actor.userId())
                || access.canReview(actor));
    }

    @Override
    public void requireRead(Access actor, long outcomeId) {
        var scope = ModuleAccess.required(ext.outcomeScope(outcomeId));
        boolean publicOutcome = ("APPROVED".equals(scope.status()) || "ARCHIVED".equals(scope.status()))
                && ("PUBLISHED".equals(scope.projectStatus()) || "ARCHIVED".equals(scope.projectStatus()));
        // 展示中心向所有登录用户公开已通过成果的简介与附件。
        if (publicOutcome) return;
        boolean owner = actor.userId() == scope.submitterId() || actor.userId() == scope.creatorId()
                || (scope.leaderId() != null && scope.leaderId() == actor.userId()) || access.canReview(actor);
        if (owner && !ModuleAccess.student(actor)) return;
        if (ModuleAccess.student(actor)) ModuleAccess.allow(false);
        access.projectStaff(actor, scope.scopeOrgId());
    }
}