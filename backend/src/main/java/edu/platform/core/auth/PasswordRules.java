package edu.platform.core.auth;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class PasswordRules {
    private PasswordRules() {
    }

    public static void check(String password) {
        int characters = password == null ? 0 : password.codePointCount(0, password.length());
        int bytes = password == null ? 0 : password.getBytes(StandardCharsets.UTF_8).length;
        if (password == null || password.isBlank() || characters < 8 || characters > 64 || bytes > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "密码须为 8 至 64 个字符、UTF-8 不超过 72 字节，且不能只包含空白");
        }
    }
}
