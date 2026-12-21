package edu.platform.core.org;

import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface OrgMapper {
    // 从当前授权出发而不是先取全校再剪枝。深度上限来自四级组织约束。
    @Select("""
            WITH RECURSIVE visible AS (
                SELECT id, parent_id, org_type, org_code, org_name, status, 0 AS depth
                FROM sys_org WHERE id = #{rootId}
                UNION ALL
                SELECT c.id, c.parent_id, c.org_type, c.org_code, c.org_name, c.status, v.depth + 1
                FROM sys_org c JOIN visible v ON c.parent_id = v.id
                WHERE v.depth < 3 AND v.org_type != 'CLASS'
            )
            SELECT id, parent_id, org_type, org_code, org_name, status FROM visible ORDER BY id
            """)
    List<OrgNode> descendants(long rootId);

    // 一次组织写事务只锁定相关节点，和换院操作竞争时必须基于最新的父子关系校验。
    @Select("SELECT id,parent_id,org_type,org_code,org_name,status FROM sys_org WHERE id=#{id} FOR UPDATE")
    OrgNode lock(long id);

    @Insert("""
            INSERT INTO sys_org (parent_id, org_type, org_code, org_name)
            VALUES (#{parentId}, #{orgType}, #{orgCode}, #{orgName})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(NewOrg row);

    @Update("""
            UPDATE sys_org SET parent_id=#{parentId}, org_code=#{orgCode}, org_name=#{orgName}
            WHERE id=#{id}
            """)
    void update(OrgNode node);

    @Insert("""
            INSERT INTO sys_audit_log(actor_user_id, action, biz_type, biz_id, scope_org_id)
            VALUES (#{actorId}, #{action}, 'ORG', #{orgId}, #{orgId})
            """)
    void audit(long actorId, String action, long orgId);

    /** 仅插入时需要接收 JDBC 回填的主键，查询结果仍使用不可变记录。 */
    class NewOrg {
        Long id;
        final long parentId;
        final OrgNode.Type orgType;
        final String orgCode;
        final String orgName;

        NewOrg(OrgNode node) {
            parentId = node.parentId();
            orgType = node.orgType();
            orgCode = node.orgCode();
            orgName = node.orgName();
        }
    }
}
