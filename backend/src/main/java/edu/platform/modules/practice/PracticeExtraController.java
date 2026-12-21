package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/** 公益实践中不隶属于单个项目的查询与签到接口。 */
@RestController
@RequestMapping("/api/practice")
class PracticeExtraController {
    private final PracticeService service;

    PracticeExtraController(PracticeService service) {
        this.service = service;
    }

    record CheckinBody(@NotBlank @Size(max=32) String code) {}

    @PostMapping("/checkin-by-code")
    ApiResult<Void> checkinByCode(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                  @Valid @RequestBody CheckinBody body) {
        service.checkinByCode(actor, body.code());
        return ApiResult.ok(null);
    }

    @GetMapping("/leaders")
    ApiResult<List<PracticeExtMapper.Leader>> leaders(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.leaders(actor));
    }

    @GetMapping("/outcomes")
    ApiResult<List<PracticeService.ShowcaseView>> outcomes(
            @RequestAttribute(Access.ATTRIBUTE) Access actor,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long collegeOrgId) {
        return ApiResult.ok(service.showcase(actor, keyword, collegeOrgId));
    }

    @GetMapping("/outcomes/colleges")
    ApiResult<List<PracticeExtMapper.CollegeOption>> outcomeColleges(
            @RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.showcaseColleges(actor));
    }
}