package edu.platform.core.directory;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class RegistrationController {
    private final RegistrationService service;

    RegistrationController(RegistrationService service) {
        this.service = service;
    }

    @PostMapping(value = "/api/users/invitations", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<RegistrationService.Issued> invite(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                @RequestBody RegistrationService.Issue request) {
        return ApiResult.ok(service.issue(actor, request));
    }

    @PostMapping(value = "/api/auth/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<RegistrationService.Registered> register(@RequestBody RegistrationService.Register request) {
        return ApiResult.ok(service.register(request));
    }
}
