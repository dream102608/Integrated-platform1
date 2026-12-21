package edu.platform.core.archive;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/archive")
class ArchiveController {
    private final ArchiveService service;

    ArchiveController(ArchiveService service) {
        this.service = service;
    }

    @GetMapping("/me")
    ApiResult<ArchiveService.Detail> me(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.me(actor));
    }

    @GetMapping("/students")
    ApiResult<ArchiveService.Page> students(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int size,
                                            @RequestParam(required = false) Long orgId,
                                            @RequestParam(defaultValue = "") String keyword) {
        return ApiResult.ok(service.page(actor, page, size, orgId, keyword));
    }

    @GetMapping("/students/{id}")
    ApiResult<ArchiveService.Detail> detail(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        return ApiResult.ok(service.detail(actor, id));
    }

    @GetMapping("/export")
    ResponseEntity<byte[]> export(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                  @RequestParam(required = false) Long orgId,
                                  @RequestParam(defaultValue = "") String keyword) {
        byte[] content = service.export(actor, orgId, keyword);
        String filename = URLEncoder.encode("学生公益档案.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(content);
    }
}