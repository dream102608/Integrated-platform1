package edu.platform.core.notification;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
class NotificationController {
    private final NotificationService service;
    NotificationController(NotificationService service) { this.service = service; }

    @GetMapping
    ApiResult<NotificationService.Inbox> inbox(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.inbox(actor));
    }

    @PostMapping("/{id}/read")
    ApiResult<Void> read(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.read(actor, id);
        return ApiResult.ok(null);
    }

    @PostMapping("/read-all")
    ApiResult<Void> readAll(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        service.readAll(actor);
        return ApiResult.ok(null);
    }
}
