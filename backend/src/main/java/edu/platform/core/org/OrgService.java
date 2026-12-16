package edu.platform.core.org;

import edu.platform.core.auth.Access;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class OrgService {
    private final OrgMapper mapper;
    private final OrgScope scope;

    OrgService(OrgMapper mapper, OrgScope scope) {
        this.mapper = mapper;
        this.scope = scope;
    }

    record Input(@NotNull @Positive Long parentId, String orgCode, String orgName) {}

    @Transactional
    public OrgNode save(Access actor, Long id, Input input) {
        scope.requireAdmin(actor);
        String code = input.orgCode() == null ? "" : input.orgCode().strip();
        String name = input.orgName() == null ? "" : input.orgName().strip();
        if (!code.matches("[A-Za-z0-9_-]{1,64}") || name.isBlank() || name.codePointCount(0, name.length()) > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写有效的组织编码和名称");
        }
        if (id != null && id == actor.orgId()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "不能修改当前授权根组织");
        }
        OrgNode old = id == null ? null : active(id);
        OrgNode parent = active(input.parentId());
        // 两端都必须可见：只验证新父级会允许把别处的班级移入本院。
        var visible = scope.ids(actor);
        if (!visible.contains(parent.id()) || (old != null && !visible.contains(id))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "组织不在当前授权范围内");
        }
        OrgNode.Type type = parent.orgType().childType();
        if (old != null) {
            checkMove(old, type, parent);
        }
        OrgNode node = new OrgNode(id == null ? 0 : id, parent.id(), type, code, name, "ACTIVE");
        try {
            if (old == null) {
                OrgMapper.NewOrg row = new OrgMapper.NewOrg(node);
                mapper.insert(row);
                id = row.id;
            } else {
                mapper.update(node);
            }
        } catch (DuplicateKeyException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该父级下已有相同组织编码");
        }
        mapper.audit(actor.userId(), old == null ? "ORG_CREATED" : "ORG_UPDATED", id);
        return mapper.lock(id);
    }

    private OrgNode active(long id) {
        OrgNode node = mapper.lock(id);
        if (node == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "组织不存在");
        }
        if (!"ACTIVE".equals(node.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "停用组织不能维护或添加下级");
        }
        return node;
    }

    private void checkMove(OrgNode old, OrgNode.Type type, OrgNode parent) {
        // 层级不可变，因此也不能把节点移到自己或自己的后代下。
        if (old.orgType() != type) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "组织调整不能改变原层级");
        }
        if (old.parentId().equals(parent.id())) {
            return;
        }
        // 只允许班级在同校换院。跨校会改变学校与学号的唯一性语义，应另走转学流程。
        if (type != OrgNode.Type.CLASS || !active(old.parentId()).parentId().equals(parent.parentId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "组织不能跨学校迁移");
        }
    }
}
