package edu.platform.core.dashboard;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
interface DashboardMapper {
    record Counts(long users, long students, long active, long pending) {}
    record Activity(String action, String bizType, long bizId, LocalDateTime createdAt) {}

    // 不与多角色表直接连接，避免一个人有多个授权时重复计数。空组织 COUNT 仍返回 0。
    @Select("""
            <script>
            SELECT COUNT(*), COUNT(student_no),
                   COUNT(CASE WHEN user_status='ACTIVE' THEN 1 END),
                   COUNT(CASE WHEN user_status='ACTIVE' AND must_change_password THEN 1 END)
            FROM sys_user
            WHERE org_id IN
                <foreach collection="orgIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            <if test="selfId != null">AND id = #{selfId}</if>
            </script>
            """)
    Counts counts(List<Long> orgIds, Long selfId);

    // 这里只是本人活动记录，不是越过当前角色范围的全平台日志检索。
    @Select("""
            SELECT action, biz_type, biz_id, created_at FROM sys_audit_log
            WHERE actor_user_id = #{userId}
            ORDER BY created_at DESC, id DESC LIMIT 5
            """)
    List<Activity> recent(long userId);
}
