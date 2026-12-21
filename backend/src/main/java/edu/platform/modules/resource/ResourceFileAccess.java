package edu.platform.modules.resource;

import edu.platform.core.auth.Access;
import edu.platform.core.file.BusinessFileAccess;
import edu.platform.core.modules.ModuleAccess;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class ResourceFileAccess implements BusinessFileAccess {
    private final ResourceMapper mapper;
    private final ModuleAccess access;

    ResourceFileAccess(ResourceMapper mapper, ModuleAccess access) {
        this.mapper = mapper;
        this.access = access;
    }

    @Override public String businessType() { return "TEACHING_RESOURCE"; }

    @Override
    public void requireUpload(Access actor, long resourceId) {
        var resource = ModuleAccess.required(mapper.scope(resourceId));
        requireManager(actor);
        ModuleAccess.allow(resource.creatorId() == actor.userId());
        ModuleAccess.allow(access.includes(resource.ownerOrgId(), actor.orgId())
                || access.visible(actor).contains(resource.ownerOrgId()));
        ModuleAccess.check("DRAFT".equals(resource.status()) || "REJECTED".equals(resource.status()),
                "仅草稿或驳回资源可上传附件");
    }

    @Override
    public void requireRead(Access actor, long resourceId) {
        var resource = ModuleAccess.required(mapper.scope(resourceId));
        if (ModuleAccess.student(actor)) {
            ModuleAccess.allow("PUBLISHED".equals(resource.status())
                    && access.includes(resource.ownerOrgId(), actor.orgId()));
            return;
        }
        requireManager(actor);
        ModuleAccess.allow(access.includes(resource.ownerOrgId(), actor.orgId())
                || access.visible(actor).contains(resource.ownerOrgId()));
    }

    @Override
    public void recordUse(Access actor, long resourceId, String action) {
        mapper.usage(resourceId, actor.userId(), action);
    }

    private static void requireManager(Access actor) {
        if (!List.of("PLATFORM_ADMIN", "SCHOOL_ADMIN", "COLLEGE_ADMIN", "TEACHER").contains(actor.roleCode())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "当前身份不能管理教学资源");
        }
    }
}
