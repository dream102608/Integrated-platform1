package edu.platform.core.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
class AuthInterceptor implements HandlerInterceptor {
    static final String ACCESS = "platformAccess";
    private final AuthService service;

    AuthInterceptor(AuthService service) {
        this.service = service;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response,
                             Object handler) {
        if (isPublic(request)) {
            return true;
        }
        HttpSession session = request.getSession(false);
        Long userId = session == null ? null : (Long) session.getAttribute(AuthService.USER_ID);
        Long version = session == null ? null : (Long) session.getAttribute(AuthService.VERSION);
        Long grantId = session == null ? null : (Long) session.getAttribute(AuthService.GRANT_ID);
        if (userId == null || version == null || grantId == null) {
            throw unauthorized("请先登录");
        }
        Access access;
        try {
            access = service.restore(userId, version, grantId);
        } catch (ResponseStatusException invalid) {
            session.invalidate();
            throw invalid;
        }
        request.setAttribute(ACCESS, access);
        if (access.mustChangePassword() && !allowedWhileChanging(request)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "请先修改密码");
        }
        if (request.getRequestURI().startsWith("/api/users") && !"PLATFORM_ADMIN".equals(access.roleCode())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前身份无权管理账号");
        }
        return true;
    }

    private static boolean isPublic(HttpServletRequest request) {
        String path = request.getRequestURI();
        return ("GET".equals(request.getMethod()) && "/api/system/health".equals(path))
                || ("POST".equals(request.getMethod()) && "/api/auth/login".equals(path));
    }

    private static boolean allowedWhileChanging(HttpServletRequest request) {
        String path = request.getRequestURI();
        return ("GET".equals(request.getMethod()) && "/api/auth/me".equals(path))
                || ("PUT".equals(request.getMethod()) && "/api/auth/password".equals(path))
                || ("POST".equals(request.getMethod()) && "/api/auth/logout".equals(path))
                || ("GET".equals(request.getMethod()) && "/api/system/health".equals(path));
    }

    private static ResponseStatusException unauthorized(String message) {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, message);
    }
}
