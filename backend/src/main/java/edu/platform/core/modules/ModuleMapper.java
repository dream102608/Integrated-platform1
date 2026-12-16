package edu.platform.core.modules;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** 业务方向仅复用公共组织、学籍与审计，公共层不引用任何方向表。 */
@Mapper
interface ModuleMapper {
    @Select("""
            SELECT s.id FROM sys_org c
            JOIN sys_org d ON d.id=c.parent_id AND d.org_type='COLLEGE' AND d.status='ACTIVE'
            JOIN sys_org s ON s.id=d.parent_id AND s.org_type='SCHOOL' AND s.status='ACTIVE'
            WHERE c.id=#{classId} AND c.org_type='CLASS' AND c.status='ACTIVE'
            """)
    Long classSchool(long classId);

    @Select("""
            SELECT school_id FROM sys_user
            WHERE id=#{userId} AND org_id=#{classId} AND school_status='IN_SCHOOL'
            """)
    Long studentSchool(long userId, long classId);

    @Insert("""
            INSERT INTO sys_audit_log(actor_user_id,action,biz_type,biz_id)
            VALUES (#{actorId},#{action},#{type},#{target})
            """)
    void audit(long actorId, String action, String type, long target);
}
