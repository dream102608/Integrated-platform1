package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.file.BusinessFileAccess;
import edu.platform.core.org.OrgScope;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Component
class PracticeImportFileAccess implements BusinessFileAccess {
    private final PracticeImportMapper mapper;
    private final OrgScope scope;

    PracticeImportFileAccess(PracticeImportMapper mapper, OrgScope scope) {
        this.mapper = mapper;
        this.scope = scope;
    }

    @Override public String businessType() { return "PRACTICE_IMPORT"; }

    @Override public void requireUpload(Access actor, long batchId) {
        scope.requireAdmin(actor);
        Long org = mapper.batchScope(batchId);
        if (org == null) throw missing();
        scope.requireVisible(actor, org);
    }

    @Override public void requireRead(Access actor, long batchId) {
        requireUpload(actor, batchId);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "导入批次不存在");
    }
}
