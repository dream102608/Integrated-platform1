package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.modules.ModuleAccess.Created;
import edu.platform.core.modules.ModuleAccess.Decision;
import edu.platform.core.web.ApiResult;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/practice")
class PracticeImportController {
    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private final PracticeImportService service;

    PracticeImportController(PracticeImportService service) { this.service = service; }

    @GetMapping("/import-template")
    ResponseEntity<byte[]> template(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return excel("实践时长导入模板.xlsx", service.template(actor));
    }

    @GetMapping("/offline-template")
    ResponseEntity<byte[]> offlineTemplate(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return excel("线下时长导入模板.xlsx", service.offlineTemplate(actor));
    }

    private static ResponseEntity<byte[]> excel(String name, byte[] bytes) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
                .contentType(XLSX)
                .body(bytes);
    }

    @PostMapping(value = "/import-batches", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<PracticeImportService.ImportResult> importHours(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                               @RequestParam long scopeOrgId,
                                                               @RequestParam(required = false) String type,
                                                               @RequestParam(defaultValue = "false") boolean overwrite,
                                                               @RequestParam MultipartFile file) {
        return ApiResult.ok(service.importFile(actor, scopeOrgId, file, type, overwrite));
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

    @PostMapping("/import-batches/{id}/revoke")
    ApiResult<Integer> revokeBatch(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        return ApiResult.ok(service.revokeBatch(actor, id));
    }

    @GetMapping("/external-hours")
    ApiResult<List<PracticeImportMapper.ExternalHour>> externalHours(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.externalHours(actor));
    }

    @GetMapping("/hour-records")
    ApiResult<List<PracticeExtMapper.HourRecord>> hourRecords(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                              @RequestParam(required = false) String status,
                                                              @RequestParam(required = false) String keyword) {
        return ApiResult.ok(service.hourRecords(actor, status, keyword));
    }

    @PostMapping("/hour-records")
    ApiResult<Created> createHourRecord(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                        @Valid @RequestBody PracticeImportService.HourInput input) {
        return ApiResult.ok(service.createHourRecord(actor, input));
    }

    @PostMapping("/hour-records/{id}/review")
    ApiResult<Void> reviewHour(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                               @Valid @RequestBody Decision decision) {
        service.reviewHour(actor, id, decision);
        return ApiResult.ok(null);
    }
}