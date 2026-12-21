package edu.platform.modules.resource;

import edu.platform.core.modules.ModuleEntry.Summary;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface ResourceMapper {
    record Resource(long id, long ownerOrgId, String ownerOrgName, long creatorId, String title,
                    String resourceType, String description, String tags, String status, String reason,
                    LocalDateTime createdAt, long favoriteCount, double averageRating, int ratingCount,
                    long previewCount, long downloadCount, boolean favorited, Integer myRating, String myComment) {}
    record Scope(long ownerOrgId, long creatorId, String status) {}
    record Stats(long total, long pending, long published, long previews, long downloads,
                 double averageRating, long ratingCount) {}
    record Attachment(long id, String originalName, long fileSize, LocalDateTime createdAt, long resourceId) {}

    String SELECT = "SELECT r.id,r.owner_org_id AS ownerOrgId,o.org_name AS ownerOrgName,r.creator_id AS creatorId," +
            "r.title,r.resource_type AS resourceType,r.description,r.tags,r.status,r.reason,r.created_at AS createdAt," +
            "(SELECT COUNT(*) FROM resource_favorite f WHERE f.resource_id=r.id) AS favoriteCount," +
            "COALESCE((SELECT AVG(v.rating) FROM resource_feedback v WHERE v.resource_id=r.id),0) AS averageRating," +
            "(SELECT COUNT(*) FROM resource_feedback v WHERE v.resource_id=r.id) AS ratingCount," +
            "(SELECT COUNT(*) FROM resource_usage_log u WHERE u.resource_id=r.id AND u.action='PREVIEW') AS previewCount," +
            "(SELECT COUNT(*) FROM resource_usage_log u WHERE u.resource_id=r.id AND u.action='DOWNLOAD') AS downloadCount," +
            "EXISTS(SELECT 1 FROM resource_favorite f WHERE f.resource_id=r.id AND f.user_id=#{user}) AS favorited," +
            "(SELECT v.rating FROM resource_feedback v WHERE v.resource_id=r.id AND v.user_id=#{user}) AS myRating," +
            "(SELECT v.comment FROM resource_feedback v WHERE v.resource_id=r.id AND v.user_id=#{user}) AS myComment " +
            "FROM teaching_resource r JOIN sys_org o ON o.id=r.owner_org_id ";

    @Select("<script>" + SELECT + "WHERE r.owner_org_id IN " +
            "<foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "AND r.status&lt;&gt;'DISABLED' " +
            "<if test='keyword != null'>AND (r.title LIKE CONCAT('%',#{keyword},'%') OR r.tags LIKE CONCAT('%',#{keyword},'%'))</if> " +
            "<if test='type != null'>AND r.resource_type=#{type}</if> ORDER BY r.updated_at DESC LIMIT 500</script>")
    List<Resource> staffList(@Param("scope") List<Long> scope, @Param("user") long user,
                             @Param("keyword") String keyword, @Param("type") String type);

    @Select("<script>WITH RECURSIVE ancestors AS (SELECT id,parent_id FROM sys_org WHERE id=#{orgId} " +
            "UNION ALL SELECT p.id,p.parent_id FROM sys_org p JOIN ancestors a ON p.id=a.parent_id) " + SELECT +
            "WHERE r.status='PUBLISHED' AND r.owner_org_id IN (SELECT id FROM ancestors) " +
            "<if test='keyword != null'>AND (r.title LIKE CONCAT('%',#{keyword},'%') OR r.tags LIKE CONCAT('%',#{keyword},'%'))</if> " +
            "<if test='type != null'>AND r.resource_type=#{type}</if> ORDER BY r.updated_at DESC LIMIT 500</script>")
    List<Resource> studentList(@Param("orgId") long orgId, @Param("user") long user,
                               @Param("keyword") String keyword, @Param("type") String type);

    @Select("SELECT owner_org_id AS ownerOrgId,creator_id AS creatorId,status FROM teaching_resource WHERE id=#{id}")
    Scope scope(long id);

    @Select(SELECT + "WHERE r.id=#{id}")
    Resource find(@Param("id") long id, @Param("user") long user);

    @Insert("INSERT INTO teaching_resource(owner_org_id,creator_id,title,resource_type,description,tags) " +
            "VALUES(#{owner},#{creator},#{title},#{type},#{description},#{tags})")
    int create(@Param("owner") long owner, @Param("creator") long creator, @Param("title") String title,
               @Param("type") String type, @Param("description") String description, @Param("tags") String tags);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("UPDATE teaching_resource SET title=#{title},resource_type=#{type},description=#{description},tags=#{tags},status='DRAFT',reason=NULL " +
            "WHERE id=#{id}")
    int edit(@Param("id") long id, @Param("title") String title, @Param("type") String type,
             @Param("description") String description, @Param("tags") String tags);

    @Update("UPDATE teaching_resource SET status=#{status},reason=#{reason} WHERE id=#{id}")
    int transition(@Param("id") long id, @Param("status") String status, @Param("reason") String reason);

    @Insert("INSERT INTO teaching_resource_review(resource_id,reviewer_id,decision,reason) VALUES(#{resource},#{reviewer},#{decision},#{reason})")
    int review(@Param("resource") long resource, @Param("reviewer") long reviewer,
               @Param("decision") String decision, @Param("reason") String reason);

    @Select("<script>SELECT id,original_name AS originalName,file_size AS fileSize,created_at AS createdAt,biz_id AS resourceId " +
            "FROM sys_file WHERE biz_type='TEACHING_RESOURCE' AND biz_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> ORDER BY id</script>")
    List<Attachment> files(@Param("ids") List<Long> ids);

    @Insert("INSERT IGNORE INTO resource_favorite(resource_id,user_id) VALUES(#{resource},#{user})")
    int favorite(@Param("resource") long resource, @Param("user") long user);

    @Delete("DELETE FROM resource_favorite WHERE resource_id=#{resource} AND user_id=#{user}")
    int unfavorite(@Param("resource") long resource, @Param("user") long user);

    @Insert("INSERT INTO resource_feedback(resource_id,user_id,rating,comment) VALUES(#{resource},#{user},#{rating},#{comment}) " +
            "ON DUPLICATE KEY UPDATE rating=VALUES(rating),comment=VALUES(comment),updated_at=NOW()")
    int feedback(@Param("resource") long resource, @Param("user") long user,
                 @Param("rating") int rating, @Param("comment") String comment);

    @Insert("INSERT INTO resource_usage_log(resource_id,user_id,action) VALUES(#{resource},#{user},#{action})")
    int usage(@Param("resource") long resource, @Param("user") long user, @Param("action") String action);

    @Select("SELECT course_id FROM teaching_resource_course_link WHERE resource_id=#{resource} ORDER BY id")
    List<Long> courseIds(long resource);

    @Insert("INSERT IGNORE INTO teaching_resource_course_link(resource_id,course_id) VALUES(#{resource},#{course})")
    int linkCourse(@Param("resource") long resource, @Param("course") long course);

    @Delete("DELETE FROM teaching_resource_course_link WHERE resource_id=#{resource} AND course_id=#{course}")
    int unlinkCourse(@Param("resource") long resource, @Param("course") long course);

    @Select("<script>SELECT COUNT(*) FROM teaching_resource WHERE owner_org_id IN " +
            "<foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "AND status='PENDING' AND creator_id&lt;&gt;#{actor}</script>")
    long pending(@Param("scope") List<Long> scope, @Param("actor") long actor);

    @Select("<script>SELECT COUNT(*),COUNT(CASE WHEN status='PENDING' THEN 1 END)," +
            "COUNT(CASE WHEN status='PUBLISHED' THEN 1 END)," +
            "COALESCE(SUM((SELECT COUNT(*) FROM resource_usage_log u WHERE u.resource_id=r.id AND u.action='PREVIEW')),0)," +
            "COALESCE(SUM((SELECT COUNT(*) FROM resource_usage_log u WHERE u.resource_id=r.id AND u.action='DOWNLOAD')),0)," +
            "COALESCE((SELECT AVG(f.rating) FROM resource_feedback f JOIN teaching_resource x ON x.id=f.resource_id " +
            "WHERE x.status&lt;&gt;'DISABLED' AND x.owner_org_id IN <foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach>),0)," +
            "(SELECT COUNT(*) FROM resource_feedback f JOIN teaching_resource x ON x.id=f.resource_id WHERE x.status&lt;&gt;'DISABLED' AND x.owner_org_id IN " +
            "<foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach>) " +
            "FROM teaching_resource r WHERE r.owner_org_id IN <foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "AND r.status&lt;&gt;'DISABLED'</script>")
    Stats stats(@Param("scope") List<Long> scope);

    @Insert("INSERT INTO sys_audit_log(actor_user_id,action,biz_type,biz_id,scope_org_id) VALUES(#{actor},#{action},'RESOURCE',#{id},#{scope})")
    int audit(@Param("actor") long actor, @Param("action") String action,
              @Param("id") long id, @Param("scope") long scope);
}
