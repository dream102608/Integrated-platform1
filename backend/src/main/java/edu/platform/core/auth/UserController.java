package edu.platform.core.auth;

import edu.platform.core.web.ApiResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class UserController {
    private final AuthService service;

    UserController(AuthService service) {
        this.service = service;
    }

    @GetMapping("/api/users/page")
    ApiResult<UserPage> page(@RequestParam int page, @RequestParam int size,
                             @RequestAttribute(AuthInterceptor.ACCESS) Access access) {
        return ApiResult.ok(service.page(access, page, size));
    }

    @PutMapping("/api/users/{id}/status")
    ApiResult<Void> status(@PathVariable long id, @RequestBody StatusRequest request,
                           @RequestAttribute(AuthInterceptor.ACCESS) Access access) {
        service.changeStatus(access, id, request == null ? null : request.status());
        return ApiResult.ok(null);
    }

    @PutMapping("/api/users/{id}/password")
    ApiResult<Void> password(@PathVariable long id, @RequestBody ResetRequest request,
                             @RequestAttribute(AuthInterceptor.ACCESS) Access access) {
        service.resetPassword(access, id, request == null ? null : request.newPassword());
        return ApiResult.ok(null);
    }

    record StatusRequest(String status) {
    }

    record ResetRequest(String newPassword) {
    }
}
