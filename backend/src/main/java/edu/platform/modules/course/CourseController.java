package edu.platform.modules.course;

import edu.platform.core.auth.Access;
import edu.platform.core.file.FileInfo;
import edu.platform.core.modules.ModuleAccess.Created;
import edu.platform.core.modules.ModuleAccess.Decision;
import edu.platform.core.web.ApiResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/course/courses")
class CourseController {
    private final CourseService service;

    CourseController(CourseService service) {
        this.service = service;
    }

    @GetMapping
    ApiResult<List<CourseService.View>> list(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.list(actor));
    }

    @GetMapping("/schools")
    ApiResult<List<CourseMapper.SchoolRef>> schools(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.schools());
    }

    @PostMapping
    ApiResult<Created> create(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                              @Valid @RequestBody CourseService.Input input) {
        return ApiResult.ok(service.save(actor, null, input));
    }

    @PutMapping("/{id}")
    ApiResult<Created> edit(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                            @Valid @RequestBody CourseService.Input input) {
        return ApiResult.ok(service.save(actor, id, input));
    }

    @PostMapping(value = "/{id}/materials", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<List<FileInfo>> uploadMaterials(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                               @PathVariable long id,
                                               @RequestParam(required = false) List<MultipartFile> uploads) {
        return ApiResult.ok(service.uploadMaterials(actor, id, uploads));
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

    @PostMapping("/{id}/open")
    ApiResult<Void> open(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.open(actor, id);
        return ApiResult.ok(null);
    }

    record Schools(@NotNull @Size(max=200) List<Long> schoolIds) {}

    @PutMapping("/{id}/schools")
    ApiResult<CourseService.SchoolOpened> updateSchools(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                         @PathVariable long id,
                                                         @Valid @RequestBody Schools schools) {
        return ApiResult.ok(service.updateSchools(actor, id, schools.schoolIds()));
    }

    @PostMapping("/{id}/new-version")
    ApiResult<Created> newVersion(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        return ApiResult.ok(service.newVersion(actor, id));
    }

    record VideoUrl(@NotBlank @Size(max=1024) String url) {}

    @PostMapping("/check-video")
    ApiResult<CourseService.VideoCheck> checkVideo(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                    @Valid @RequestBody VideoUrl body) {
        return ApiResult.ok(service.checkVideo(actor, body.url()));
    }

    @PostMapping("/{id}/enroll")
    ApiResult<Void> enroll(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.enroll(actor, id);
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/progress")
    ApiResult<CourseMapper.Progress> progress(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                            @PathVariable long id, @Valid @RequestBody CourseService.Pulse pulse) {
        return ApiResult.ok(service.progress(actor, id, pulse));
    }

    record Paper(@NotEmpty @Size(max=100) List<@NotBlank @Size(max=2000) String> answers) {}

    @PostMapping("/{id}/attempts")
    ApiResult<Void> attempt(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                            @Valid @RequestBody Paper paper) {
        service.attempt(actor, id, paper.answers());
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/attempts/{attemptId}/save")
    ApiResult<Void> saveGrading(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                @PathVariable long attemptId, @Valid @RequestBody CourseService.Grading grading) {
        service.saveGrading(actor, id, attemptId, grading);
        return ApiResult.ok(null);
    }

    @GetMapping("/{id}/attempts/{attemptId}/items")
    ApiResult<List<CourseMapper.GradedItem>> gradingItems(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                            @PathVariable long id, @PathVariable long attemptId) {
        return ApiResult.ok(service.gradingItems(actor, id, attemptId));
    }

    @GetMapping("/{id}/attempts/{attemptId}/changes")
    ApiResult<List<CourseMapper.ScoreChange>> scoreChanges(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                             @PathVariable long id, @PathVariable long attemptId) {
        return ApiResult.ok(service.scoreChanges(actor, id, attemptId));
    }

    record Grade(@Min(0) @Max(100) Integer manualScore) {}

    @PostMapping("/{id}/attempts/{attemptId}/publish")
    ApiResult<Void> publish(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                            @PathVariable long attemptId, @Valid @RequestBody Grade grade) {
        service.publish(actor, id, attemptId, grade.manualScore());
        return ApiResult.ok(null);
    }

    record Withdrawal(@NotBlank @Size(max=500) String reason) {}

    @PostMapping("/{id}/attempts/{attemptId}/withdraw")
    ApiResult<Void> withdraw(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                             @PathVariable long attemptId, @Valid @RequestBody Withdrawal withdrawal) {
        service.withdraw(actor, id, attemptId, withdrawal.reason());
        return ApiResult.ok(null);
    }
}