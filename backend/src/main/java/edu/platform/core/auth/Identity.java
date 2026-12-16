package edu.platform.core.auth;

import java.util.List;

public record Identity(
        long id,
        String username,
        String realName,
        boolean mustChangePassword,
        long activeGrantId,
        List<Grant> grants) {

    public record Grant(long id, String roleCode, String roleName, long orgId, String orgName) {
    }
}
