package edu.platform.core.audit;

import edu.platform.core.audit.AuditLogService.Filter;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface AuditLogMapper {
    @Select("""
            <script>
            SELECT COUNT(*)
            FROM sys_audit_log l JOIN sys_user u ON u.id=l.actor_user_id
            WHERE l.scope_org_id IN
              <foreach collection="f.scopeIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            <if test="f.action != null and f.action != ''">AND l.action LIKE CONCAT('%',#{f.action},'%')</if>
            <if test="f.bizType != null and f.bizType != ''">AND l.biz_type=#{f.bizType}</if>
            <if test="f.actor != null and f.actor != ''">
              AND (u.real_name LIKE CONCAT('%',#{f.actor},'%') OR u.username LIKE CONCAT('%',#{f.actor},'%'))
            </if>
            <if test="f.fromTime != null">AND l.created_at &gt;= #{f.fromTime}</if>
            <if test="f.toTime != null">AND l.created_at &lt;= #{f.toTime}</if>
            </script>
            """)
    long count(@Param("f") Filter filter);

    @Select("""
            <script>
            SELECT l.id,l.actor_user_id,u.real_name AS actor_name,u.username AS actor_username,
                   l.action,l.biz_type AS biz_type,l.biz_id,l.created_at
            FROM sys_audit_log l JOIN sys_user u ON u.id=l.actor_user_id
            WHERE l.scope_org_id IN
              <foreach collection="f.scopeIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            <if test="f.action != null and f.action != ''">AND l.action LIKE CONCAT('%',#{f.action},'%')</if>
            <if test="f.bizType != null and f.bizType != ''">AND l.biz_type=#{f.bizType}</if>
            <if test="f.actor != null and f.actor != ''">
              AND (u.real_name LIKE CONCAT('%',#{f.actor},'%') OR u.username LIKE CONCAT('%',#{f.actor},'%'))
            </if>
            <if test="f.fromTime != null">AND l.created_at &gt;= #{f.fromTime}</if>
            <if test="f.toTime != null">AND l.created_at &lt;= #{f.toTime}</if>
            ORDER BY l.created_at DESC,l.id DESC LIMIT #{f.limit} OFFSET #{f.offset}
            </script>
            """)
    List<AuditLogEntry> page(@Param("f") Filter filter);
}
