package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.file.BusinessFileAccess;
import edu.platform.core.modules.ModuleAccess;
import org.springframework.stereotype.Component;

/** 项目实施过程记录附件：管理端可追加，学生按所属项目可见范围查看。 */
@Component
class PracticeRecordFileAccess implements BusinessFileAccess {
    private final PracticeExtMapper ext;
    private final ModuleAccess access;

    PracticeRecordFileAccess(PracticeExtMapper ext, ModuleAccess access) {
        this.ext = ext;
        this.access = access;
    }

    @Override public String businessType() { return "PRACTICE_RECORD"; }

    @Override
    public void requireUpload(Access actor, long recordId) {
        var scope = ModuleAccess.required(ext.recordScope(recordId));
        ModuleAccess.allow(!ModuleAccess.student(actor));
        access.projectStaff(actor, scope.scopeOrgId());
        ModuleAccess.allow(actor.userId() == scope.creatorId()
                || (scope.leaderId() != null && scope.leaderId() == actor.userId())
                || access.canReview(actor));
        ModuleAccess.check(!"ARCHIVED".equals(scope.projectStatus()) && !"CANCELLED".equals(scope.projectStatus())
                && !"TERMINATED".equals(scope.projectStatus()), "项目已归档或关闭，不能继续添加过程记录");
    }

    @Override
    public void requireRead(Access actor, long recordId) {
        var scope = ModuleAccess.required(ext.recordScope(recordId));
        if (ModuleAccess.student(actor)) {
            ModuleAccess.allow(ext.studentProjectVisible(scope.projectId(), actor.userId(), actor.orgId()) > 0);
        } else {
            access.projectStaff(actor, scope.scopeOrgId());
        }
    }
}