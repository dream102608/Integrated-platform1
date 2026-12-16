package edu.platform.core.dashboard;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DashboardController {
    private final DashboardService service;

    DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/api/dashboard")
    ApiResult<DashboardService.Snapshot> dashboard(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.load(actor));
    }
}
