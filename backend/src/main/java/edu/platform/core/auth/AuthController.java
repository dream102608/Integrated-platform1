package edu.platform.core.auth;

import edu.platform.core.web.ApiResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class AuthController {
    private final AuthService service;

    AuthController(AuthService service) {
        this.service = service;
    }

    @PostMapping(value = "/api/auth/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<Identity> login(@RequestBody LoginRequest request, HttpServletRequest http) {
        AuthService.Login login = service.login(request.account(), request.password());
        HttpSession previous = http.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        save(http.getSession(true), login);
        return ApiResult.ok(login.identity());
    }

    /** 用于页面初始化。访客是正常状态，不创建空会话，也不影响受保护的 /me 语义。 */
    @GetMapping("/api/auth/session")
    ApiResult<Identity> session(@RequestAttribute(value = Access.ATTRIBUTE, required = false) Access access) {
        return ApiResult.ok(access == null ? null : access.identity());
    }

    @GetMapping("/api/auth/me")
    ApiResult<Identity> me(@RequestAttribute(AuthInterceptor.ACCESS) Access access) {
        return ApiResult.ok(access.identity());
    }

    @PutMapping("/api/auth/password")
    ApiResult<Identity> password(@RequestBody PasswordRequest request,
                                 @RequestAttribute(AuthInterceptor.ACCESS) Access access,
                                 HttpServletRequest http) {
        if (request.oldPassword() == null || request.newPassword() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入原密码和新密码");
        }
        AuthService.Login changed = service.changePassword(access, request.oldPassword(), request.newPassword());
        http.changeSessionId();
        save(http.getSession(false), changed);
        return ApiResult.ok(changed.identity());
    }

    @PutMapping("/api/auth/grant")
    ApiResult<Identity> grant(@RequestBody GrantRequest request,
                              @RequestAttribute(AuthInterceptor.ACCESS) Access access,
                              HttpServletRequest http) {
        AuthService.Login changed = service.switchGrant(access, request.grantId());
        save(http.getSession(false), changed);
        return ApiResult.ok(changed.identity());
    }

    @PostMapping(value = "/api/auth/logout", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<Void> logout(HttpServletRequest http) {
        HttpSession session = http.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ApiResult.ok(null);
    }

    /** 验证码入口仅对已存在手机号生效，不自动注册。 */
    @PostMapping(value = "/api/auth/sms-code", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<Void> smsCode(@RequestBody SmsCodeRequest request) {
        service.sendSmsCode(request.mobile());
        return ApiResult.ok(null);
    }

    @PostMapping(value = "/api/auth/sms-login", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<Identity> smsLogin(@RequestBody SmsLoginRequest request, HttpServletRequest http) {
        AuthService.Login login = service.smsLogin(request.mobile(), request.code());
        HttpSession previous = http.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        save(http.getSession(true), login);
        return ApiResult.ok(login.identity());
    }

    private static void save(HttpSession session, AuthService.Login login) {
        if (session == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "会话已失效，请重新登录");
        session.setAttribute(AuthService.SessionIdentity.KEY,
                new AuthService.SessionIdentity(login.identity().id(), login.authVersion(), login.grantId()));
    }

    record LoginRequest(String account, String password) {
    }

    record PasswordRequest(String oldPassword, String newPassword) {
    }

    record GrantRequest(Long grantId) {
    }

    record SmsCodeRequest(String mobile) {
    }

    record SmsLoginRequest(String mobile, String code) {
    }
}
