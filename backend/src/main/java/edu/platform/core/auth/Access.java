package edu.platform.core.auth;

record Access(long userId, long authVersion, long grantId, String roleCode,
              boolean mustChangePassword, Identity identity) {
}
