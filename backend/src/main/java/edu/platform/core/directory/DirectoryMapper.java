package edu.platform.core.directory;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface DirectoryMapper extends BaseMapper<DirectoryUser> {
    // 两次查询共用同一个条件，避免总数暴露范围外人数。INSTR 将 %、_ 等当作文字查找。
    // 学生仅按本人 ID；其余身份若没有可见节点，必须返回空集，不能省略范围条件。
    String FILTER = """
            FROM sys_user u JOIN sys_org o ON o.id = u.org_id
            WHERE
            <choose>
              <when test="filter.selfId != null">u.id = #{filter.selfId}</when>
              <when test="!filter.orgIds.isEmpty()">
                u.org_id IN
                <foreach collection="filter.orgIds" item="org" open="(" separator="," close=")">
                  #{org}
                </foreach>
              </when>
              <otherwise>1 = 0</otherwise>
            </choose>
            <if test="filter.keyword != ''">
              AND (INSTR(u.username, #{filter.keyword}) > 0
                OR INSTR(u.real_name, #{filter.keyword}) > 0
                OR INSTR(u.student_no, #{filter.keyword}) > 0)
            </if>
            """;

    @Select("<script>SELECT COUNT(*) " + FILTER + "</script>")
    long countPeople(@Param("filter") Filter filter);

    @Select("""
            <script>
            SELECT u.id, u.username, u.real_name, u.mobile, u.org_id, o.org_name,
                   u.student_no, u.school_status, u.user_status,
                   u.major, u.grade, u.enrollment_year
            """ + FILTER + " ORDER BY u.id LIMIT #{size} OFFSET #{offset}</script>")
    List<PersonRow> people(@Param("filter") Filter filter, @Param("offset") long offset,
                           @Param("size") int size);

    // 一人可有多个授权。先按人分页，再批量查本页授权，防止一人占多条分页记录。
    // 不筛掉上级或暂时停用的角色，避免下级管理员借其中一条低级授权修改整个账号。
    @Select("""
            <script>
            SELECT ur.user_id, r.role_code, ur.scope_org_id
            FROM sys_user_role ur JOIN sys_role r ON r.id = ur.role_id
            WHERE ur.user_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY ur.id
            </script>
            """)
    List<Binding> bindings(@Param("ids") List<Long> ids);

    @Select("SELECT org_id FROM sys_user WHERE id = #{id} FOR UPDATE")
    Long lockUserOrg(long id);

    // 创建时锁定目标节点直至提交，避免检查过学院范围后班级恰好被调走。
    @Select("SELECT parent_id, org_type, status FROM sys_org WHERE id = #{id} FOR SHARE")
    Org lockOrg(long id);

    @Select("SELECT id FROM sys_role WHERE role_code = #{code} AND status = 'ACTIVE' FOR SHARE")
    Long activeRoleId(String code);

    @Select("""
            SELECT CASE
              WHEN EXISTS(SELECT 1 FROM sys_user WHERE username = #{username}) THEN '用户名已存在'
              WHEN EXISTS(SELECT 1 FROM sys_user WHERE mobile = #{mobile}) THEN '手机号已存在'
              WHEN EXISTS(SELECT 1 FROM sys_user
                          WHERE school_id = #{schoolId} AND student_no = #{studentNo}) THEN '本校学号已存在'
            END
            """)
    String duplicateReason(DirectoryUser user);

    @Insert("""
            INSERT INTO sys_user_role(user_id, role_id, scope_org_id)
            VALUES (#{userId}, #{roleId}, #{orgId})
            """)
    void bind(@Param("userId") long userId, @Param("roleId") long roleId, @Param("orgId") long orgId);

    @Insert("""
            INSERT INTO sys_audit_log(actor_user_id, action, biz_type, biz_id, scope_org_id)
            VALUES (#{actorId}, #{action}, #{bizType}, #{bizId},
              CASE WHEN #{bizType}='ORG' THEN #{bizId}
                   ELSE (SELECT org_id FROM sys_user WHERE id=#{bizId}) END)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void audit(Audit event);

    record Filter(Long selfId, List<Long> orgIds, String keyword) {
    }

    record PersonRow(long id, String username, String realName, String mobile,
                     long orgId, String orgName, String studentNo, String schoolStatus, String userStatus,
                     String major, String grade, Integer enrollmentYear) {
    }

    record Binding(long userId, String roleCode, long scopeOrgId) {
    }

    record Org(Long parentId, String orgType, String status) {
    }

    /** 只记录操作者、动作与业务目标。导入批次号使用数据库回填的本条审计主键。 */
    class Audit {
        Long id;
        final long actorId;
        final String action;
        final String bizType;
        final long bizId;

        Audit(long actorId, String action, String bizType, long bizId) {
            this.actorId = actorId;
            this.action = action;
            this.bizType = bizType;
            this.bizId = bizId;
        }
    }
}
