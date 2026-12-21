package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.modules.ModuleAccess.Created;
import edu.platform.core.modules.ModuleAccess.Decision;
import edu.platform.core.web.ApiResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/practice/projects")
class PracticeController {
    private final PracticeService service;

    PracticeController(PracticeService service) {
        this.service = service;
    }

    @GetMapping
    ApiResult<List<PracticeService.View>> list(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.list(actor));
    }

    @PostMapping
    ApiResult<Created> create(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                              @Valid @RequestBody PracticeService.Input input) {
        return ApiResult.ok(service.save(actor, null, input));
    }

    @PutMapping("/{id}")
    ApiResult<Created> edit(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                            @Valid @RequestBody PracticeService.Input input) {
        return ApiResult.ok(service.save(actor, id, input));
    }

    @PostMapping("/{id}/submit-review")
    ApiResult<Void> submit(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.submit(actor, id);
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/review")
    ApiResult<Void> review(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                           @Valid @RequestBody Decision decision) {
        service.review(actor, id, decision);
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/archive")
    ApiResult<Void> archive(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.archive(actor, id);
        return ApiResult.ok(null);
    }

    record Reason(@NotBlank @Size(max=500) String reason) {}

    @PostMapping("/{id}/cancel")
    ApiResult<Void> cancel(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                           @Valid @RequestBody Reason body) {
        service.cancel(actor, id, body.reason());
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/terminate")
    ApiResult<Void> terminate(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                              @Valid @RequestBody Reason body) {
        service.terminate(actor, id, body.reason());
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/signup")
    ApiResult<Void> signup(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.signup(actor, id);
        return ApiResult.ok(null);
    }

    // 自助签到不从请求中接收学生 ID；指定学生的补签入口须另外校验教师/管理员权限。
    @PostMapping("/{id}/checkin")
    ApiResult<Void> checkin(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.checkin(actor, id, null);
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/participants/{studentId}/checkin")
    ApiResult<Void> supplement(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                               @PathVariable long studentId) {
        service.checkin(actor, id, studentId);
        return ApiResult.ok(null);
    }

    record CheckinCodeView(String code, LocalDateTime expiresAt, String url) {}

    @PostMapping("/{id}/checkin-code")
    ApiResult<CheckinCodeView> checkinCode(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                           HttpServletRequest request) {
        var code = service.ensureCheckinCode(actor, id);
        return ApiResult.ok(new CheckinCodeView(code.code(), code.expiresAt(), checkinUrl(request, code.code())));
    }

    @GetMapping("/{id}/qrcode")
    ResponseEntity<byte[]> qrcode(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                  HttpServletRequest request) {
        var code = service.ensureCheckinCode(actor, id);
        byte[] png = QrCodes.png(checkinUrl(request, code.code()), 360);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_PNG).body(png);
    }

    private static String checkinUrl(HttpServletRequest request, String code) {
        String host = request.getHeader("Host");
        String origin = host == null || host.isBlank()
                ? request.getScheme() + "://" + request.getServerName()
                : request.getScheme() + "://" + host;
        return origin + "/practice?checkinCode=" + code;
    }

    @PostMapping(value = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<Void> attachments(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                @RequestParam(required = false) List<MultipartFile> attachments) {
        service.addProjectFiles(actor, id, attachments);
        return ApiResult.ok(null);
    }

    @PostMapping(value = "/{id}/records", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<Void> record(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                           @RequestParam String title, @RequestParam String content,
                           @RequestParam(required = false) String recordedAt,
                           @RequestParam(required = false) List<MultipartFile> attachments) {
        LocalDateTime when = parseTime(recordedAt);
        service.addRecord(actor, id, title, content, when, attachments);
        return ApiResult.ok(null);
    }

    @PostMapping(value = "/{id}/outcomes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<Void> outcome(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                            @RequestParam String title, @RequestParam String category,
                            @RequestParam String summary,
                            @RequestParam(required = false) List<MultipartFile> attachments) {
        service.submitOutcome(actor, id, title, category, summary, attachments);
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/outcomes/{outcomeId}/review")
    ApiResult<Void> reviewOutcome(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                  @PathVariable long outcomeId, @Valid @RequestBody Decision decision) {
        service.reviewOutcome(actor, id, outcomeId, decision);
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/outcomes/{outcomeId}/archive")
    ApiResult<Void> archiveOutcome(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                   @PathVariable long outcomeId) {
        service.archiveOutcome(actor, id, outcomeId);
        return ApiResult.ok(null);
    }

    private static LocalDateTime parseTime(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDateTime.parse(value.strip());
        } catch (DateTimeParseException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "记录时间格式不正确");
        }
    }

    record Submission(@NotBlank @Size(max=5000) String content) {}

    @PostMapping(value = "/{id}/submissions", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<Void> result(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                           @Valid @RequestBody Submission input) {
        service.submitResult(actor, id, input.content());
        return ApiResult.ok(null);
    }

    @PostMapping(value = "/{id}/submissions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<Void> resultWithAttachments(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                          @RequestParam String content,
                                          @RequestParam(required = false) List<MultipartFile> attachments) {
        if (content == null || content.isBlank() || content.length() > 5000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "成果内容不能为空且不能超过 5000 个字符");
        }
        service.submitResult(actor, id, content, attachments);
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/participants/{studentId}/review")
    ApiResult<Void> reviewResult(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                 @PathVariable long studentId, @Valid @RequestBody Decision decision) {
        service.reviewResult(actor, id, studentId, decision);
        return ApiResult.ok(null);
    }
}