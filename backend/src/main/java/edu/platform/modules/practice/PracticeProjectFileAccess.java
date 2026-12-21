package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.file.BusinessFileAccess;
import edu.platform.core.modules.ModuleAccess;
import org.springframework.stereotype.Component;

/** 项目本身附件：创建人/负责人/授权管理员可上传，学生按项目可见范围下载。 */
@Component
class PracticeProjectFileAccess implements BusinessFileAccess {
    private final PracticeExtMapper ext;
    private final ModuleAccess access;

    PracticeProjectFileAccess(PracticeExtMapper ext, ModuleAccess access) {
        this.ext = ext;
        this.access = access;
    }

    @Override public String businessType() { return "PRACTICE_PROJECT"; }

    @Override
    public void requireUpload(Access actor, long projectId) {
        var scope = ModuleAccess.required(ext.projectScope(projectId));
        ModuleAccess.allow(!ModuleAccess.student(actor));
        access.projectStaff(actor, scope.scopeOrgId());
        ModuleAccess.allow(actor.userId() == scope.creatorId()
                || (scope.leaderId() != null && scope.leaderId() == actor.userId())
                || access.canReview(actor));
        ModuleAccess.check(!"CANCELLED".equals(scope.status()) && !"TERMINATED".equals(scope.status()),
                "项目已取消或终止，不能上传附件");
    }

    @Override
    public void requireRead(Access actor, long projectId) {
        var scope = ModuleAccess.required(ext.projectScope(projectId));
        if (ModuleAccess.student(actor)) {
            ModuleAccess.allow(ext.studentProjectVisible(projectId, actor.userId(), actor.orgId()) > 0);
        } else {
            access.projectStaff(actor, scope.scopeOrgId());
        }
    }
}