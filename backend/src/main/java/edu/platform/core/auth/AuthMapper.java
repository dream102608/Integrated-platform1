package edu.platform.core.auth;

import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface AuthMapper {
    @Select("""
            SELECT id, username, real_name, password_hash, user_status,
                   must_change_password, auth_version
            FROM sys_user
            WHERE username = #{account} OR mobile = #{account}
            """)
    List<AccountRow> findByAccount(String account);

    @Select("""
            SELECT id, username, real_name, password_hash, user_status,
                   must_change_password, auth_version
            FROM sys_user WHERE id = #{id}
            """)
    AccountRow findById(long id);

    @Select("""
            SELECT ur.id, r.role_code, r.role_name, o.id AS org_id, o.org_name
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id
            JOIN sys_org o ON o.id = ur.scope_org_id
            WHERE ur.user_id = #{userId}
              AND r.status = 'ACTIVE' AND o.status = 'ACTIVE'
              AND (r.role_code <> 'PLATFORM_ADMIN' OR (o.id = 1 AND o.org_type = 'PLATFORM'))
            ORDER BY ur.id
            """)
    List<GrantRow> findGrants(long userId);

    @Update("""
            UPDATE sys_user
            SET password_hash = #{passwordHash}, must_change_password = #{mustChange},
                auth_version = auth_version + 1
            WHERE id = #{id} AND auth_version = #{authVersion}
            """)
    int updatePassword(@Param("id") long id, @Param("passwordHash") String passwordHash,
                       @Param("mustChange") boolean mustChange, @Param("authVersion") long authVersion);

    @Update("""
            UPDATE sys_user
            SET user_status = #{status}, auth_version = auth_version + 1
            WHERE id = #{id} AND auth_version = #{authVersion}
            """)
    int updateStatus(@Param("id") long id, @Param("status") String status,
                     @Param("authVersion") long authVersion);

    @Insert("""
            INSERT INTO sys_audit_log (actor_user_id, action, biz_type, biz_id)
            VALUES (#{actorId}, #{action}, 'USER', #{targetId})
            """)
    int insertAudit(@Param("actorId") long actorId, @Param("action") String action,
                    @Param("targetId") long targetId);

    @Select("SELECT COUNT(*) FROM sys_user")
    long countUsers();

    @Select("""
            SELECT id, username, real_name, user_status, must_change_password
            FROM sys_user ORDER BY id LIMIT #{size} OFFSET #{offset}
            """)
    List<UserRow> pageUsers(@Param("offset") long offset, @Param("size") int size);
}
