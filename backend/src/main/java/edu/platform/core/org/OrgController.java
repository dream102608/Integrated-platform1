package edu.platform.core.org;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orgs")
class OrgController {
    private final OrgScope scope;
    private final OrgService service;

    OrgController(OrgScope scope, OrgService service) {
        this.scope = scope;
        this.service = service;
    }

    @GetMapping("/tree")
    ApiResult<List<OrgNode>> tree(@RequestAttribute(Access.ATTRIBUTE) Access actor) {
        return ApiResult.ok(scope.tree(actor));
    }

    @PostMapping
    ApiResult<OrgNode> create(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                              @Valid @RequestBody OrgService.Input input) {
        return ApiResult.ok(service.save(actor, null, input));
    }

    @PutMapping("/{id}")
    ApiResult<OrgNode> edit(@RequestAttribute(Access.ATTRIBUTE) Access actor, @PathVariable long id,
                            @Valid @RequestBody OrgService.Input input) {
        return ApiResult.ok(service.save(actor, id, input));
    }
}
