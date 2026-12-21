package edu.platform.modules.course;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/course/question-bank")
class QuestionBankController {
    private final QuestionBankService service;
    QuestionBankController(QuestionBankService service) { this.service = service; }

    @GetMapping
    ApiResult<List<QuestionBankMapper.BankQuestion>> list(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                           @RequestParam(required = false) Long courseId) {
        return ApiResult.ok(service.list(actor, courseId));
    }

    @GetMapping("/manage")
    ApiResult<List<QuestionBankMapper.BankQuestion>> manage(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                             @RequestParam(required = false) String type,
                                                             @RequestParam(required = false) String difficulty,
                                                             @RequestParam(required = false) String status,
                                                             @RequestParam(required = false) String keyword) {
        return ApiResult.ok(service.manage(actor, type, difficulty, status, keyword));
    }

    @PostMapping
    ApiResult<Void> create(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                           @Valid @RequestBody QuestionBankService.Input input) {
        service.save(actor, null, input);
        return ApiResult.ok(null);
    }

    @PutMapping("/{id}")
    ApiResult<Void> update(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                           @Valid @RequestBody QuestionBankService.Input input) {
        service.save(actor, id, input);
        return ApiResult.ok(null);
    }

    @PutMapping("/{id}/disable")
    ApiResult<Void> disable(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.disable(actor, id);
        return ApiResult.ok(null);
    }

    @PutMapping("/{id}/enable")
    ApiResult<Void> enable(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.enable(actor, id);
        return ApiResult.ok(null);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<QuestionBankService.ImportResult> importFile(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                            @RequestParam(required = false) Long ownerOrgId,
                                                            @RequestParam(required = false) Long courseId,
                                                            @RequestParam MultipartFile file) {
        return ApiResult.ok(service.importFile(actor, ownerOrgId, courseId, file));
    }
}
