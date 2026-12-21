package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.modules.ModuleAccess.Created;
import edu.platform.core.modules.ModuleAccess.Decision;
import edu.platform.core.web.ApiResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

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
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "成果内容不能为空且不能超过 5000 个字符");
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
