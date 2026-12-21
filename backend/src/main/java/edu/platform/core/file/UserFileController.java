package edu.platform.core.file;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/files")
class UserFileController {
    private final UserFileService service;

    UserFileController(UserFileService service) {
        this.service = service;
    }

    @GetMapping
    ApiResult<List<FileInfo>> list(@RequestAttribute(Access.ATTRIBUTE) Access actor, @RequestParam long userId) {
        return ApiResult.ok(service.list(actor, userId));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<FileInfo> upload(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                               @RequestParam long userId, @RequestParam MultipartFile file) {
        return ApiResult.ok(service.upload(actor, userId, file));
    }

    @GetMapping("/{id}/download")
    ResponseEntity<byte[]> download(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        // 鉴权或读取失败时仍由全局异常处理返回 JSON。成功时只允许下载，避免浏览器内联执行内容。
        var download = service.download(actor, id);
        var attachment = ContentDisposition.attachment().filename(download.name(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment.toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(download.contentType()))
                .body(download.bytes());
    }

    @GetMapping("/{id}/preview")
    ResponseEntity<byte[]> preview(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id) {
        var preview = service.preview(actor, id);
        var inline = ContentDisposition.inline().filename(preview.name(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, inline.toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(preview.contentType()))
                .body(preview.bytes());
    }
}
