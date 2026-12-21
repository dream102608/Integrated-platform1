package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.file.BusinessFileAccess;
import edu.platform.core.modules.ModuleAccess;
import org.springframework.stereotype.Component;

@Component
class PracticeFileAccess implements BusinessFileAccess {
    private final PracticeMapper mapper;
    private final ModuleAccess access;

    PracticeFileAccess(PracticeMapper mapper, ModuleAccess access) {
        this.mapper = mapper;
        this.access = access;
    }

    @Override public String businessType() { return "PRACTICE_SUBMISSION"; }

    @Override
    public void requireUpload(Access actor, long submissionId) {
        var scope = ModuleAccess.required(mapper.fileScope(submissionId));
        ModuleAccess.allow(ModuleAccess.student(actor) && actor.userId() == scope.studentId());
    }

    @Override
    public void requireRead(Access actor, long submissionId) {
        var scope = ModuleAccess.required(mapper.fileScope(submissionId));
        if (ModuleAccess.student(actor)) {
            ModuleAccess.allow(actor.userId() == scope.studentId());
        } else {
            access.staff(actor, scope.classId());
        }
    }
}
