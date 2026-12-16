package edu.platform.core.auth;

import edu.platform.core.web.ApiResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AuthController {
    private final AuthService service;

    AuthController(AuthService service) {
        this.service = service;
    }

    @PostMapping("/api/auth/login")
    ApiResult<Identity> login(@RequestBody LoginRequest request, HttpServletRequest http) {
        if (request == null || blank(request.account()) || request.password() == null || request.password().isEmpty()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "请输入账号和密码");
        }
        AuthService.Login login = service.login(request.account(), request.password());
        HttpSession previous = http.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        save(http.getSession(true), login);
        return ApiResult.ok(login.identity());
    }

    @GetMapping("/api/auth/me")
    ApiResult<Identity> me(@RequestAttribute(AuthInterceptor.ACCESS) Access access) {
        return ApiResult.ok(access.identity());
    }

    @PutMapping("/api/auth/password")
    ApiResult<Identity> password(@RequestBody PasswordRequest request,
                                 @RequestAttribute(AuthInterceptor.ACCESS) Access access,
                                 HttpServletRequest http) {
        if (request == null || request.oldPassword() == null || request.newPassword() == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "请输入原密码和新密码");
        }
        save(http.getSession(false), service.changePassword(access, request.oldPassword(), request.newPassword()));
        return ApiResult.ok(service.restore(access.userId(),
                (long) http.getSession(false).getAttribute(AuthService.VERSION), access.grantId()).identity());
    }

    @PutMapping("/api/auth/grant")
    ApiResult<Identity> grant(@RequestBody GrantRequest request,
                              @RequestAttribute(AuthInterceptor.ACCESS) Access access,
                              HttpServletRequest http) {
        save(http.getSession(false), service.switchGrant(access, request == null ? null : request.grantId()));
        return ApiResult.ok(service.restore(access.userId(), access.authVersion(),
                (long) http.getSession(false).getAttribute(AuthService.GRANT_ID)).identity());
    }

    @PostMapping("/api/auth/logout")
    ApiResult<Void> logout(HttpServletRequest http) {
        HttpSession session = http.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ApiResult.ok(null);
    }

    private static void save(HttpSession session, AuthService.Login login) {
        session.setAttribute(AuthService.USER_ID, login.identity().id());
        session.setAttribute(AuthService.VERSION, login.authVersion());
        session.setAttribute(AuthService.GRANT_ID, login.grantId());
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    record LoginRequest(String account, String password) {
    }

    record PasswordRequest(String oldPassword, String newPassword) {
    }

    record GrantRequest(Long grantId) {
    }
}
