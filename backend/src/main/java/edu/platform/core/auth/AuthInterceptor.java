package edu.platform.core.auth;

import edu.platform.core.auth.AuthService.SessionIdentity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Component
class AuthInterceptor implements HandlerInterceptor {
    static final String ACCESS = Access.ATTRIBUTE;
    private final AuthService service;

    AuthInterceptor(AuthService service) {
        this.service = service;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 使用 Spring 已匹配的路由，路径前缀或部署 context-path 不参与白名单判断。
        String route = request.getMethod() + " " + request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        response.setHeader("Cache-Control", "no-store");
        if ("GET /api/system/health".equals(route) || "POST /api/auth/login".equals(route)
                || "POST /api/auth/sms-code".equals(route) || "POST /api/auth/sms-login".equals(route)) {
            return true;
        }
        boolean probe = "GET /api/auth/session".equals(route);
        boolean registration = "POST /api/auth/register".equals(route);
        Access access = restore(request.getSession(false));
        if (access == null) {
            if (probe || registration) return true;
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录或重新登录");
        }
        if (registration) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先退出当前账号再注册");
        }
        request.setAttribute(ACCESS, access);
        if (access.mustChangePassword() && !probe && !allowedWhileChanging(route)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "请先修改密码");
        }
        // 人员名册与账号安全均使用 /api/users；由各自 Service 校验动作及数据范围。
        // AuthService 的账号分页、启停与重置仍一律要求平台超级管理员。
        return true;
    }

    private Access restore(HttpSession session) {
        if (session == null || !(session.getAttribute(SessionIdentity.KEY) instanceof SessionIdentity saved)) {
            return null;
        }
        try {
            return service.restore(saved.userId(), saved.version(), saved.grantId());
        } catch (ResponseStatusException invalid) {
            // 只有身份确实失效才清理，不将数据库异常伪装为“未登录”。
            if (invalid.getStatusCode().value() != 401) throw invalid;
            try {
                if (session.getAttribute(SessionIdentity.KEY) == saved) session.invalidate();
            } catch (IllegalStateException alreadyClosed) {
                // 并行加载的其他请求可能已经注销了同一个会话。
            }
            return null;
        }
    }

    private static boolean allowedWhileChanging(String route) {
        return switch (route) {
            case "GET /api/auth/me", "PUT /api/auth/password", "POST /api/auth/logout" -> true;
            default -> false;
        };
    }
}
