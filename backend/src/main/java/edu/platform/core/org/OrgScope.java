package edu.platform.core.org;

import edu.platform.core.auth.Access;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * 公共组织范围，用于人员名册、附件和工作台。授权根与账号归属可能不同：
 * 例如教师切换授课班级，当前范围必须跟随 grant 而不是 sys_user.org_id。
 * 学生的组织范围只用于班级展示，读取人员或附件时还必须限定本人 ID。
 */
@Service
public class OrgScope {
    private static final Set<String> ADMIN_ROLES = Set.of("PLATFORM_ADMIN", "SCHOOL_ADMIN", "COLLEGE_ADMIN");
    private final OrgMapper mapper;

    OrgScope(OrgMapper mapper) {
        this.mapper = mapper;
    }

    public boolean isAdmin(Access actor) {
        return ADMIN_ROLES.contains(actor.roleCode());
    }

    public void requireAdmin(Access actor) {
        if (!isAdmin(actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前角色没有管理权限");
        }
    }

    public List<OrgNode> tree(Access actor) {
        List<OrgNode> nodes = mapper.descendants(actor.orgId());
        if (nodes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前授权组织不可用");
        }
        return nodes;
    }

    public List<Long> ids(Access actor) {
        return tree(actor).stream().map(OrgNode::id).toList();
    }

    public List<Long> idsUnder(Access actor, long rootId) {
        requireVisible(actor, rootId);
        List<OrgNode> nodes = mapper.descendants(rootId);
        if (nodes.stream().noneMatch(node -> node.id() == rootId && "ACTIVE".equals(node.status()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择有效组织");
        }
        return nodes.stream().filter(node -> "ACTIVE".equals(node.status()))
                .map(OrgNode::id).toList();
    }

    public void requireVisible(Access actor, long orgId) {
        if (!ids(actor).contains(orgId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "组织不在当前授权范围内");
        }
    }
}
