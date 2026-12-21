package edu.platform.core.directory;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import org.springframework.http.MediaType;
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

/** A3 人员资料。账号启停、重置密码仍由 A1 处理，不随资料编辑权限下放。 */
@RestController
@RequestMapping("/api/users")
class DirectoryController {
    private final DirectoryService directory;
    private final StudentImportService imports;

    DirectoryController(DirectoryService directory, StudentImportService imports) {
        this.directory = directory;
        this.imports = imports;
    }

    @GetMapping("/directory")
    ApiResult<DirectoryPage> page(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                  @RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "10") int size,
                                  @RequestParam(defaultValue = "") String keyword) {
        return ApiResult.ok(directory.page(actor, page, size, keyword));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<Created> create(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                              @RequestBody Create request) {
        return ApiResult.ok(new Created(directory.create(actor, request)));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiResult<Void> edit(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                         @PathVariable long id, @RequestBody Edit request) {
        directory.edit(actor, id, request);
        return ApiResult.ok(null);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResult<StudentImportService.Result> importStudents(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                          @RequestParam MultipartFile file,
                                                          @RequestParam long orgId,
                                                          @RequestParam String password) {
        return ApiResult.ok(imports.importStudents(actor, file, orgId, password));
    }

    // 请求与响应分开建模，新增的初始密码和数据库中的哈希都不会进入人员列表。
    record Create(String username, String realName, String mobile, Long orgId,
                  String roleCode, String studentNo, String password) {
    }

    record Created(long id) {
    }

    record Edit(String realName, String mobile, String schoolStatus,
                String major, String grade, Integer enrollmentYear) {
    }
}
