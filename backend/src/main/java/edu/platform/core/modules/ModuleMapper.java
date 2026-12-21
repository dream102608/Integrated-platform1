package edu.platform.core.modules;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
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

    @Select("""
            SELECT COUNT(*) FROM sys_org c
            LEFT JOIN sys_org p1 ON p1.id=c.parent_id
            LEFT JOIN sys_org p2 ON p2.id=p1.parent_id
            LEFT JOIN sys_org p3 ON p3.id=p2.parent_id
            WHERE c.id=#{orgId} AND #{scopeOrgId} IN (c.id,p1.id,p2.id,p3.id)
            """)
    int scopeContains(@Param("scopeOrgId") long scopeOrgId, @Param("orgId") long orgId);

    @Select("SELECT COUNT(*) FROM sys_org WHERE id=#{orgId} AND status='ACTIVE'")
    int activeOrg(@Param("orgId") long orgId);

    @Insert("""
            INSERT INTO sys_audit_log(actor_user_id,action,biz_type,biz_id,scope_org_id)
            VALUES (#{actorId},#{action},#{type},#{target},#{scopeOrgId})
            """)
    void audit(@Param("actorId") long actorId, @Param("action") String action,
               @Param("type") String type, @Param("target") long target,
               @Param("scopeOrgId") long scopeOrgId);
}
