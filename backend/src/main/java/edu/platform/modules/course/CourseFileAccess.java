package edu.platform.modules.course;

import edu.platform.core.auth.Access;
import edu.platform.core.file.BusinessFileAccess;
import edu.platform.core.modules.ModuleAccess;
import org.springframework.stereotype.Component;

@Component
class CourseFileAccess implements BusinessFileAccess {
    private final CourseMapper mapper;
    private final ModuleAccess access;

    CourseFileAccess(CourseMapper mapper, ModuleAccess access) {
        this.mapper = mapper;
        this.access = access;
    }

    @Override public String businessType() { return "COURSE_MATERIAL"; }

    @Override
    public void requireUpload(Access actor, long courseId) {
        var course = ModuleAccess.required(mapper.materialScope(courseId));
        access.staff(actor, course.classId());
        ModuleAccess.allow(course.creatorId() == actor.userId());
        ModuleAccess.check("DRAFT".equals(course.status()) || "REJECTED".equals(course.status()),
                "只有草稿或驳回课程可上传资料");
    }

    @Override
    public void requireRead(Access actor, long courseId) {
        var course = ModuleAccess.required(mapper.materialScope(courseId));
        if (ModuleAccess.student(actor)) {
            ModuleAccess.allow("OPEN".equals(course.status()) && access.inSchool(actor) == course.schoolId()
                    && mapper.enrollment(courseId, actor.userId()) != null);
        } else {
            access.staff(actor, course.classId());
        }
    }
}
