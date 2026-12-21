package edu.platform.core.stats;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stats")
class StatsController {
    private final StatsService service;

    StatsController(StatsService service) {
        this.service = service;
    }

    @GetMapping("/overview")
    ApiResult<StatsService.Overview> overview(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                              @RequestParam(required = false) Long orgId) {
        return ApiResult.ok(service.overview(actor, orgId));
    }

    @GetMapping("/export")
    ResponseEntity<byte[]> export(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                  @RequestParam(required = false) Long orgId) {
        byte[] content = service.export(actor, orgId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("统计分析报表.xlsx", StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(content);
    }
}