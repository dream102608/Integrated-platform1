package edu.platform.modules.course;

import edu.platform.core.auth.Access;
import edu.platform.core.modules.CourseLinkAccess;
import edu.platform.core.modules.ModuleAccess;
import org.springframework.stereotype.Component;

@Component
class CourseResourceLinkAccess implements CourseLinkAccess {
    private final CourseMapper mapper;
    private final ModuleAccess access;

    CourseResourceLinkAccess(CourseMapper mapper, ModuleAccess access) {
        this.mapper = mapper;
        this.access = access;
    }

    @Override
    public void requireResourceLink(Access actor, long courseId, long resourceOrgId) {
        var course = ModuleAccess.required(mapper.materialScope(courseId));
        access.staff(actor, course.classId());
        ModuleAccess.allow(access.includes(resourceOrgId, course.classId()));
        ModuleAccess.check("PUBLISHED".equals(course.status()) || "OPEN".equals(course.status()),
                "资源只能关联已审核课程");
    }
}
