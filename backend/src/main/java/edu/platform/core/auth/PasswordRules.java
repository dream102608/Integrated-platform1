package edu.platform.core.auth;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class PasswordRules {
    private PasswordRules() {
    }

    public static void check(String password) {
        checkInputLength(password);
        if (password.isBlank() || password.codePointCount(0, password.length()) < 8) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "密码须为 8 至 64 个字符、UTF-8 不超过 72 字节，且不能只包含空白");
        }
    }

    // 登录时不套用新密码的最短长度规则，但必须在交给 BCrypt 前统一限制 UTF-8 字节数。
    static void checkInputLength(String password) {
        if (password == null || password.codePointCount(0, password.length()) > 64
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码最多 64 个字符且不能超过 72 字节");
        }
    }
}
