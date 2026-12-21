package edu.platform.modules.practice;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 公益实践第二批扩展表：参与单位、时间线、过程记录、正式成果、线下时长审核。 */
@Mapper
interface PracticeExtMapper {
    record ProjectUnit(long projectId, long orgId, String orgName, String orgType) {}
    record Timeline(long id, long projectId, Long actorId, String actorName, String action, String detail,
                    LocalDateTime createdAt) {}
    record RecordRow(long id, long projectId, long authorId, String authorName, String title, String content,
                     LocalDateTime recordedAt, LocalDateTime createdAt) {}
    record OutcomeRow(long id, long projectId, String title, String category, String summary, long submitterId,
                      String submitterName, String status, Long reviewerId, LocalDateTime reviewedAt,
                      String reason, LocalDateTime archivedAt, LocalDateTime createdAt) {}
    record ShowcaseOutcome(long id, long projectId, String projectTitle, String mode, Long collegeId,
                           String collegeName, String title, String category, String summary,
                           String submitterName, String status, LocalDateTime archivedAt, LocalDateTime createdAt) {}
    record CollegeOption(long id, String name) {}
    record Leader(long id, String realName, String orgName) {}
    record HourRecord(long id, long batchId, long studentId, String studentName, String studentNo,
                      long studentOrgId, String entryType, String approvalStatus, String externalSource,
                      String externalKey, String activityName, BigDecimal hours, LocalDateTime completedAt,
                      String reviewReason, String submitterName, String reviewerName, LocalDateTime reviewedAt,
                      LocalDateTime createdAt) {}
    record HourReviewTarget(long id, long studentId, long studentOrgId, String activityName, BigDecimal hours,
                            String approvalStatus, String status) {}
    record ProjectScope(long classId, long scopeOrgId, Long leaderId, long creatorId, String status) {}
    record RecordScope(long projectId, long classId, long scopeOrgId, Long leaderId, long creatorId,
                       String projectStatus) {}
    record OutcomeScope(long id, long projectId, long classId, long scopeOrgId, Long leaderId, long creatorId,
                        long submitterId, String status, String projectStatus) {}

    @Select("<script>SELECT u.project_id,u.org_id,o.org_name,o.org_type FROM practice_project_unit u " +
            "JOIN sys_org o ON o.id=u.org_id WHERE u.project_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "ORDER BY u.project_id,o.id</script>")
    List<ProjectUnit> units(@Param("ids") List<Long> ids);

    @Delete("DELETE FROM practice_project_unit WHERE project_id=#{projectId}")
    void clearUnits(long projectId);

    @Insert("<script>INSERT INTO practice_project_unit(project_id,org_id) VALUES " +
            "<foreach collection='orgIds' item='orgId' separator=','>(#{projectId},#{orgId})</foreach></script>")
    void insertUnits(@Param("projectId") long projectId, @Param("orgIds") List<Long> orgIds);

    @Select("SELECT COUNT(*) FROM practice_project_unit pu JOIN sys_org d ON d.id=#{orgId} " +
            "LEFT JOIN sys_org p1 ON p1.id=d.parent_id LEFT JOIN sys_org p2 ON p2.id=p1.parent_id " +
            "LEFT JOIN sys_org p3 ON p3.id=p2.parent_id " +
            "WHERE pu.project_id=#{projectId} AND pu.org_id IN (d.id,p1.id,p2.id,p3.id)")
    int unitCovers(@Param("projectId") long projectId, @Param("orgId") long orgId);

    @Select("<script>SELECT t.id,t.project_id,t.actor_id,u.real_name AS actor_name,t.action,t.detail,t.created_at " +
            "FROM practice_timeline t LEFT JOIN sys_user u ON u.id=t.actor_id WHERE t.project_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "ORDER BY t.created_at,t.id</script>")
    List<Timeline> timeline(@Param("ids") List<Long> ids);

    @Insert("INSERT INTO practice_timeline(project_id,actor_id,action,detail) " +
            "VALUES(#{projectId},#{actorId},#{action},#{detail})")
    void addTimeline(@Param("projectId") long projectId, @Param("actorId") Long actorId,
                     @Param("action") String action, @Param("detail") String detail);

    @Select("<script>SELECT r.id,r.project_id,r.author_id,u.real_name AS author_name,r.title,r.content," +
            "r.recorded_at,r.created_at FROM practice_record r JOIN sys_user u ON u.id=r.author_id " +
            "WHERE r.project_id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "ORDER BY r.recorded_at DESC,r.id DESC</script>")
    List<RecordRow> records(@Param("ids") List<Long> ids);

    @Insert("INSERT INTO practice_record(project_id,author_id,title,content,recorded_at) " +
            "VALUES(#{projectId},#{authorId},#{title},#{content},#{recordedAt})")
    void insertRecord(@Param("projectId") long projectId, @Param("authorId") long authorId,
                      @Param("title") String title, @Param("content") String content,
                      @Param("recordedAt") LocalDateTime recordedAt);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Select("<script>SELECT o.id,o.project_id,o.title,o.category,o.summary,o.submitter_id," +
            "u.real_name AS submitter_name,o.status,o.reviewer_id,o.reviewed_at,o.reason,o.archived_at,o.created_at " +
            "FROM practice_outcome o JOIN sys_user u ON u.id=o.submitter_id WHERE o.project_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "ORDER BY o.id DESC</script>")
    List<OutcomeRow> outcomes(@Param("ids") List<Long> ids);

    @Select("SELECT o.id,o.project_id,o.title,o.category,o.summary,o.submitter_id," +
            "u.real_name AS submitter_name,o.status,o.reviewer_id,o.reviewed_at,o.reason,o.archived_at,o.created_at " +
            "FROM practice_outcome o JOIN sys_user u ON u.id=o.submitter_id WHERE o.id=#{id}")
    OutcomeRow outcome(long id);

    @Insert("INSERT INTO practice_outcome(project_id,title,category,summary,submitter_id) " +
            "VALUES(#{projectId},#{title},#{category},#{summary},#{submitterId})")
    void insertOutcome(@Param("projectId") long projectId, @Param("title") String title,
                       @Param("category") String category, @Param("summary") String summary,
                       @Param("submitterId") long submitterId);

    @Update("UPDATE practice_outcome SET status=#{status},reviewer_id=#{reviewer},reviewed_at=NOW(),reason=#{reason} " +
            "WHERE id=#{id} AND status='PENDING'")
    int reviewOutcome(@Param("id") long id, @Param("status") String status,
                      @Param("reviewer") long reviewer, @Param("reason") String reason);

    @Update("UPDATE practice_outcome SET status='ARCHIVED',archived_at=NOW() WHERE id=#{id} AND status='APPROVED'")
    int archiveOutcome(long id);

    @Select("<script>SELECT o.id,o.project_id,p.title AS project_title,p.mode,college.id AS college_id," +
            "COALESCE(college.org_name,'未分学院') AS college_name,o.title,o.category,o.summary," +
            "u.real_name AS submitter_name,o.status,o.archived_at,o.created_at " +
            "FROM practice_outcome o JOIN practice_project p ON p.id=o.project_id " +
            "JOIN sys_user u ON u.id=o.submitter_id JOIN sys_org c ON c.id=p.class_id " +
            "LEFT JOIN sys_org college ON college.id=c.parent_id " +
            "WHERE o.status IN ('APPROVED','ARCHIVED') AND p.status IN ('PUBLISHED','ARCHIVED') " +
            "<if test=\"keyword != null and keyword != ''\">AND INSTR(o.title,#{keyword}) &gt; 0</if> " +
            "<if test=\"collegeId != null\">AND college.id=#{collegeId}</if> " +
            "ORDER BY COALESCE(o.archived_at,o.created_at) DESC,o.id DESC LIMIT 200</script>")
    List<ShowcaseOutcome> showcase(@Param("keyword") String keyword, @Param("collegeId") Long collegeId);

    @Select("SELECT DISTINCT college.id,college.org_name AS name FROM practice_outcome o " +
            "JOIN practice_project p ON p.id=o.project_id JOIN sys_org c ON c.id=p.class_id " +
            "JOIN sys_org college ON college.id=c.parent_id " +
            "WHERE o.status IN ('APPROVED','ARCHIVED') AND p.status IN ('PUBLISHED','ARCHIVED') " +
            "ORDER BY college.org_name")
    List<CollegeOption> showcaseColleges();

    @Select("<script>SELECT DISTINCT u.id,u.real_name,o.org_name FROM sys_user u " +
            "JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id " +
            "JOIN sys_org o ON o.id=u.org_id WHERE u.user_status='ACTIVE' AND r.role_code&lt;&gt;'STUDENT' " +
            "AND o.id IN <foreach collection='orgIds' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "ORDER BY u.real_name LIMIT 200</script>")
    List<Leader> leaders(@Param("orgIds") List<Long> orgIds);

    @Select("SELECT COUNT(*) FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id " +
            "JOIN sys_role r ON r.id=ur.role_id WHERE u.id=#{id} AND u.user_status='ACTIVE' AND r.role_code<>'STUDENT'")
    int leaderEligible(long id);

    @Select("SELECT p.class_id,COALESCE(p.scope_org_id,p.class_id) AS scope_org_id,p.leader_id,p.creator_id,p.status " +
            "FROM practice_project p WHERE p.id=#{id}")
    ProjectScope projectScope(long id);

    @Select("SELECT r.project_id,p.class_id,COALESCE(p.scope_org_id,p.class_id) AS scope_org_id,p.leader_id," +
            "p.creator_id,p.status AS project_status " +
            "FROM practice_record r JOIN practice_project p ON p.id=r.project_id WHERE r.id=#{id}")
    RecordScope recordScope(long id);

    @Select("SELECT o.id,o.project_id,p.class_id,COALESCE(p.scope_org_id,p.class_id) AS scope_org_id,p.leader_id," +
            "p.creator_id,o.submitter_id,o.status,p.status AS project_status " +
            "FROM practice_outcome o JOIN practice_project p ON p.id=o.project_id WHERE o.id=#{id}")
    OutcomeScope outcomeScope(long id);

    @Select("SELECT COUNT(*) FROM practice_project p JOIN sys_org d ON d.id=#{orgId} " +
            "LEFT JOIN sys_org p1 ON p1.id=d.parent_id LEFT JOIN sys_org p2 ON p2.id=p1.parent_id " +
            "LEFT JOIN sys_org p3 ON p3.id=p2.parent_id WHERE p.id=#{projectId} " +
            "AND (p.status='PUBLISHED' OR EXISTS (SELECT 1 FROM practice_participant t " +
            "WHERE t.project_id=p.id AND t.student_id=#{student})) " +
            "AND (COALESCE(p.scope_org_id,p.class_id) IN (d.id,p1.id,p2.id,p3.id) " +
            "OR EXISTS (SELECT 1 FROM practice_project_unit pu WHERE pu.project_id=p.id " +
            "AND pu.org_id IN (d.id,p1.id,p2.id,p3.id)) " +
            "OR EXISTS (SELECT 1 FROM practice_participant t WHERE t.project_id=p.id AND t.student_id=#{student}))")
    int studentProjectVisible(@Param("projectId") long projectId, @Param("student") long student,
                              @Param("orgId") long orgId);

    @Select("<script>SELECT id,original_name AS originalName,file_size AS fileSize,created_at AS createdAt,biz_id AS bizId " +
            "FROM sys_file WHERE biz_type=#{type} AND biz_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> ORDER BY id</script>")
    List<PracticeMapper.SubmissionFile> files(@Param("type") String type, @Param("ids") List<Long> ids);

    @Select("SELECT id FROM practice_external_hours WHERE student_id=#{student} AND activity_name=#{name} " +
            "AND completed_at=#{completedAt} AND status='ACTIVE' LIMIT 1")
    Long duplicateHour(@Param("student") long student, @Param("name") String name,
                       @Param("completedAt") LocalDateTime completedAt);

    @Update("UPDATE practice_external_hours SET hours=#{hours},approval_status=#{approval}," +
            "reviewed_by=NULL,reviewed_at=NULL,review_reason=NULL WHERE id=#{id}")
    void overwriteHour(@Param("id") long id, @Param("hours") BigDecimal hours, @Param("approval") String approval);

    @Select("<script>SELECT h.id,h.batch_id,h.student_id,u.real_name AS student_name,u.student_no,h.student_org_id," +
            "h.entry_type,h.approval_status,h.external_source,h.external_key,h.activity_name,h.hours,h.completed_at," +
            "h.review_reason,su.real_name AS submitter_name,ru.real_name AS reviewer_name,h.reviewed_at,h.created_at " +
            "FROM practice_external_hours h JOIN sys_user u ON u.id=h.student_id " +
            "LEFT JOIN sys_user su ON su.id=h.submitted_by LEFT JOIN sys_user ru ON ru.id=h.reviewed_by " +
            "WHERE h.status='ACTIVE' AND h.student_org_id IN " +
            "<foreach collection='orgIds' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "<if test=\"status != null and status != ''\">AND h.approval_status=#{status}</if> " +
            "<if test=\"keyword != null and keyword != ''\">AND (INSTR(u.real_name,#{keyword}) &gt; 0 " +
            "OR INSTR(IFNULL(u.student_no,''),#{keyword}) &gt; 0 OR INSTR(h.activity_name,#{keyword}) &gt; 0)</if> " +
            "ORDER BY FIELD(h.approval_status,'PENDING','APPROVED','REJECTED'),h.id DESC LIMIT 500</script>")
    List<HourRecord> hourRecords(@Param("orgIds") List<Long> orgIds, @Param("status") String status,
                                 @Param("keyword") String keyword);

    @Select("SELECT id,student_id,student_org_id,activity_name,hours,approval_status,status " +
            "FROM practice_external_hours WHERE id=#{id}")
    HourReviewTarget hourTarget(long id);

    @Update("UPDATE practice_external_hours SET approval_status=#{status},reviewed_by=#{reviewer}," +
            "reviewed_at=NOW(),review_reason=#{reason} WHERE id=#{id} AND approval_status='PENDING' AND status='ACTIVE'")
    int reviewHour(@Param("id") long id, @Param("status") String status, @Param("reviewer") long reviewer,
                   @Param("reason") String reason);

    @Insert("INSERT INTO sys_audit_log(actor_user_id,action,biz_type,biz_id,scope_org_id) " +
            "VALUES(#{actor},#{action},'PRACTICE_HOURS',#{bizId},#{scope})")
    void audit(@Param("actor") long actor, @Param("action") String action, @Param("bizId") long bizId,
               @Param("scope") long scope);
}