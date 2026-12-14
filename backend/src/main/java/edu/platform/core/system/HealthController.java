package edu.platform.core.system;

import edu.platform.core.web.ApiResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {
    record Health(String backend, String database) {}

    private final HealthService service;

    HealthController(HealthService service) {
        this.service = service;
    }

    @GetMapping("/api/system/health")
    ResponseEntity<ApiResult<Health>> health() {
        if (service.databaseAvailable()) {
            return ResponseEntity.ok(ApiResult.ok(new Health("UP", "UP")));
        }
        return ResponseEntity.status(503).body(
                new ApiResult<>(503, "数据库连接失败", new Health("UP", "DOWN")));
    }
}
