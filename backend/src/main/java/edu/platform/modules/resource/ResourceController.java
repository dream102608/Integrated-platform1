package edu.platform.modules.resource;

import edu.platform.core.auth.Access;
import edu.platform.core.file.FileInfo;
import edu.platform.core.modules.ModuleAccess.Created;
import edu.platform.core.modules.ModuleAccess.Decision;
import edu.platform.core.web.ApiResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/resources")
class ResourceController {
    private final ResourceService service;

    ResourceController(ResourceService service) {
        this.service = service;
    }

    @GetMapping({"", "/page"})
    ApiResult<List<ResourceService.View>> list(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) String type) {
        return ApiResult.ok(service.list(actor, keyword, type));
    }

    @GetMapping("/stats")
    ApiResult<ResourceMapper.Stats> stats(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(service.stats(actor));
    }

    @PostMapping
    ApiResult<Created> create(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                              @RequestBody ResourceService.Input input) {
        return ApiResult.ok(service.save(actor, null, input));
    }

    @PutMapping("/{id}")
    ApiResult<Created> edit(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                            @RequestBody ResourceService.Input input) {
        return ApiResult.ok(service.save(actor, id, input));
    }

    @PostMapping(value = "/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<List<FileInfo>> upload(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                     @RequestParam(required = false) List<MultipartFile> uploads) {
        return ApiResult.ok(service.upload(actor, id, uploads));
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

    @PutMapping("/{id}/favorites")
    ApiResult<Void> favorite(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.favorite(actor, id, true);
        return ApiResult.ok(null);
    }

    @DeleteMapping("/{id}/favorites")
    ApiResult<Void> unfavorite(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        service.favorite(actor, id, false);
        return ApiResult.ok(null);
    }

    record Feedback(@Min(1) @Max(5) int rating, @Size(max = 500) String comment) {}

    @PostMapping("/{id}/reviews")
    ApiResult<Void> rate(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                         @Valid @RequestBody Feedback feedback) {
        service.rate(actor, id, feedback.rating(), feedback.comment());
        return ApiResult.ok(null);
    }

    @PostMapping("/{id}/courses/{courseId}")
    ApiResult<Void> linkCourse(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                               @PathVariable long courseId) {
        service.linkCourse(actor, id, courseId);
        return ApiResult.ok(null);
    }

    @DeleteMapping("/{id}/courses/{courseId}")
    ApiResult<Void> unlinkCourse(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                                 @PathVariable long courseId) {
        service.unlinkCourse(actor, id, courseId);
        return ApiResult.ok(null);
    }
}
