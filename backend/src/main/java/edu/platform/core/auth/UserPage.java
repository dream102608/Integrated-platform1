package edu.platform.core.auth;

import java.util.List;

public record UserPage(long total, List<UserItem> records) {
    public record UserItem(long id, String username, String realName,
                           String userStatus, boolean mustChangePassword) {
    }
}
