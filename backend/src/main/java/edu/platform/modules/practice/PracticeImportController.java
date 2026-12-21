package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import java.util.List;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/practice")
class PracticeImportController {
    private final PracticeImportService service;

    PracticeImportController(PracticeImportService service) { this.service = service; }

    @GetMapping("/import-template")
    ResponseEntity<byte[]> template(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        byte[] bytes = service.template(actor);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("实践时长导入模板.xlsx", StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @PostMapping(value = "/import-batches", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<PracticeImportService.ImportResult> importHours(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                               @RequestParam long scopeOrgId,
                                                               @RequestParam MultipartFile file) {
        return ApiResult.ok(service.importFile(actor, scopeOrgId, file));
    }

    @GetMapping("/import-batches")
    ApiResult<List<PracticeImportMapper.Batch>> batches(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.batches(actor));
    }

    @GetMapping("/import-batches/{id}")
    ApiResult<PracticeImportService.BatchView> batch(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                      @PathVariable long id) {
        return ApiResult.ok(service.batch(actor, id));
    }

    @GetMapping("/external-hours")
    ApiResult<List<PracticeImportMapper.ExternalHour>> externalHours(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.externalHours(actor));
    }
}
