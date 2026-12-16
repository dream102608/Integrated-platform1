package edu.platform.core.directory;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface RegistrationMapper {
    record Invitation(long schoolId, long classId, String studentNo, String realName, String mobile,
                      String codeHash, long grantId, LocalDateTime expiresAt) {}
    record Previous(long classId, Long usedBy) {}

    @Select("""
            SELECT class_id, used_by FROM sys_registration_invite
            WHERE school_id=#{schoolId} AND student_no=#{studentNo} FOR UPDATE
            """)
    Previous previous(long schoolId, String studentNo);

    @Insert("""
            INSERT INTO sys_registration_invite
                (school_id,class_id,student_no,real_name,mobile,code_hash,issuer_grant_id,expires_at)
            VALUES (#{schoolId},#{classId},#{studentNo},#{realName},#{mobile},#{codeHash},#{grantId},#{expiresAt})
            """)
    void insert(Invitation invite);

    @Update("""
            UPDATE sys_registration_invite
            SET class_id=#{classId}, student_no=#{studentNo}, real_name=#{realName}, mobile=#{mobile},
                code_hash=#{codeHash}, issuer_grant_id=#{grantId}, expires_at=#{expiresAt}
            WHERE school_id=#{schoolId} AND student_no=#{studentNo} AND used_at IS NULL
            """)
    int replace(Invitation invite);

    // 锁定当前邀请直至注册完成。两个并发注册请求中，后到者只能看到前一事务提交后的状态。
    @Select("""
            SELECT school_id,class_id,student_no,real_name,mobile,code_hash,issuer_grant_id,expires_at
            FROM sys_registration_invite
            WHERE code_hash=#{hash} AND used_at IS NULL AND issuer_grant_id IS NOT NULL
            FOR UPDATE
            """)
    Invitation lock(String hash);

    // 签发后可能发生班级换院、管理员停用或授权撤销。注册时不能沿用签发当时的权限结论。
    @Select("""
            SELECT g.id FROM sys_user_role g
            JOIN sys_user u ON u.id=g.user_id AND u.user_status='ACTIVE'
            JOIN sys_role r ON r.id=g.role_id AND r.status='ACTIVE'
            JOIN sys_org c ON c.id=#{classId} AND c.org_type='CLASS' AND c.status='ACTIVE'
            JOIN sys_org d ON d.id=c.parent_id AND d.org_type='COLLEGE' AND d.status='ACTIVE'
            JOIN sys_org s ON s.id=d.parent_id AND s.org_type='SCHOOL' AND s.status='ACTIVE'
            JOIN sys_org p ON p.id=s.parent_id AND p.org_type='PLATFORM' AND p.status='ACTIVE'
            WHERE g.id=#{grantId} AND s.id=#{schoolId} AND p.id=1 AND (
                (r.role_code='PLATFORM_ADMIN' AND g.scope_org_id=p.id) OR
                (r.role_code='SCHOOL_ADMIN' AND g.scope_org_id=s.id) OR
                (r.role_code='COLLEGE_ADMIN' AND g.scope_org_id=d.id)
            ) FOR SHARE
            """)
    Long validGrant(Invitation invite);

    @Update("""
            UPDATE sys_registration_invite SET used_by=#{userId}, used_at=#{now}
            WHERE code_hash=#{hash} AND used_at IS NULL AND expires_at > #{now}
            """)
    int consume(String hash, long userId, LocalDateTime now);
}
