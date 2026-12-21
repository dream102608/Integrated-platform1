package edu.platform.modules.practice;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import edu.platform.core.modules.ModuleEntry.Summary;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface PracticeMapper {
    record Project(long id, long classId, String className, long scopeOrgId, String scopeOrgName,
                   long creatorId, Long leaderId, String leaderName, String title, String description,
                   String requirement, String allowedTypes, String mode, BigDecimal hours,
                   Boolean issueCertificate, String checkinCode, LocalDateTime checkinCodeExpiresAt,
                   LocalDateTime startsAt, LocalDateTime endsAt, String status, String reason) {}
    record Participant(long id, long projectId, long studentId, String studentName, String status,
                       LocalDateTime createdAt, LocalDateTime checkedAt, Long submissionId, String content,
                       LocalDateTime submittedAt, String reason, LocalDateTime reviewedAt,
                       BigDecimal awardedHours, String certificateNo, LocalDateTime issuedAt) {}
    record FileScope(long studentId, long classId) {}

    String PROJECT = """
            SELECT p.id,p.class_id,c.org_name,COALESCE(p.scope_org_id,p.class_id) AS scope_org_id,
                   s.org_name AS scope_org_name,p.creator_id,p.leader_id,
                   COALESCE(lu.real_name,cu.real_name) AS leader_name,
                   p.title,p.description,p.requirement,p.allowed_types,p.mode,p.hours,p.issue_certificate,
                   p.checkin_code,p.checkin_code_expires_at,p.starts_at,p.ends_at,p.status,p.reason
            FROM practice_project p JOIN sys_org c ON c.id=p.class_id
            JOIN sys_org s ON s.id=COALESCE(p.scope_org_id,p.class_id)
            JOIN sys_user cu ON cu.id=p.creator_id
            LEFT JOIN sys_user lu ON lu.id=p.leader_id
            """;

    @Select("<script>" + PROJECT + """
            WHERE (COALESCE(p.scope_org_id,p.class_id) IN
            <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
            OR EXISTS (
              SELECT 1 FROM sys_org d
              LEFT JOIN sys_org p1 ON p1.id=d.parent_id
              LEFT JOIN sys_org p2 ON p2.id=p1.parent_id
              LEFT JOIN sys_org p3 ON p3.id=p2.parent_id
              WHERE d.id IN <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
                AND COALESCE(p.scope_org_id,p.class_id) IN (d.id,p1.id,p2.id,p3.id)
            )
            OR EXISTS (
              SELECT 1 FROM practice_project_unit pu
              JOIN sys_org d ON d.id IN <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
              LEFT JOIN sys_org p1 ON p1.id=d.parent_id
              LEFT JOIN sys_org p2 ON p2.id=p1.parent_id
              LEFT JOIN sys_org p3 ON p3.id=p2.parent_id
              WHERE pu.project_id=p.id AND pu.org_id IN (d.id,p1.id,p2.id,p3.id)
            )
            <if test="self != null">
              OR EXISTS (SELECT 1 FROM practice_participant own WHERE own.project_id=p.id AND own.student_id=#{self})
            </if>
            )
            <if test="self == null">
              AND (COALESCE(p.scope_org_id,p.class_id) IN
                <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
                OR EXISTS (SELECT 1 FROM practice_project_unit pu WHERE pu.project_id=p.id AND pu.org_id IN
                <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>)
                OR p.status='PUBLISHED' OR (p.status='ARCHIVED' AND EXISTS (
                  SELECT 1 FROM practice_participant t WHERE t.project_id=p.id
                    AND COALESCE(t.student_org_id,(SELECT u.org_id FROM sys_user u WHERE u.id=t.student_id))
                      IN <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
                )))
            </if>
            <if test="self != null">
              AND (p.status='PUBLISHED' OR (p.status='ARCHIVED' AND EXISTS (
                SELECT 1 FROM practice_participant t WHERE t.project_id=p.id AND t.student_id=#{self})))
            </if>
            ORDER BY p.id DESC
            </script>
            """)
    List<Project> projects(List<Long> classes, Long self);

    // 以参与记录为粒度，而非提交历史；驳回重交多次也只算一个任务、一份时长。
    @Select("""
            SELECT COUNT(CASE WHEN u.school_status='IN_SCHOOL' AND p.status='PUBLISHED'
                       AND (t.status IN ('CHECKED','REJECTED') OR
                            (t.status='SIGNED' AND (p.mode='ONLINE' OR (p.starts_at <= #{now} AND p.ends_at > #{now}))))
                       THEN 1 END),
                   COALESCE(SUM(a.hours),0), COUNT(a.participant_id)
            FROM practice_participant t
            JOIN sys_user u ON u.id=t.student_id
            JOIN practice_project p ON p.id=t.project_id
            LEFT JOIN practice_award a ON a.participant_id=t.id
            JOIN sys_org c ON c.id=COALESCE(t.student_org_id,#{classId})
            LEFT JOIN sys_org p1 ON p1.id=c.parent_id
            LEFT JOIN sys_org p2 ON p2.id=p1.parent_id
            LEFT JOIN sys_org p3 ON p3.id=p2.parent_id
            WHERE t.student_id=#{student} AND COALESCE(p.scope_org_id,p.class_id) IN (c.id,p1.id,p2.id,p3.id)
            """)
    Summary studentSummary(long student, long classId, LocalDateTime now);

    // 待审项目只计项目本身，已发布项目按待审核成果逐份计算。
    @Select("""
            <script>
            SELECT COUNT(DISTINCT CASE WHEN #{admin} AND p.creator_id != #{actor} AND p.status='PENDING'
                                        THEN p.id END) + COUNT(t.id)
            FROM practice_project p
            LEFT JOIN practice_participant t ON t.project_id=p.id AND p.status='PUBLISHED'
                    AND t.status='SUBMITTED' AND t.student_id != #{actor}
            LEFT JOIN sys_user u ON u.id=t.student_id
            WHERE (COALESCE(p.scope_org_id,p.class_id) IN
            <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
            OR EXISTS (
              SELECT 1 FROM sys_org d
              LEFT JOIN sys_org p1 ON p1.id=d.parent_id
              LEFT JOIN sys_org p2 ON p2.id=p1.parent_id
              LEFT JOIN sys_org p3 ON p3.id=p2.parent_id
              WHERE d.id IN <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
                AND COALESCE(p.scope_org_id,p.class_id) IN (d.id,p1.id,p2.id,p3.id)
            )
            OR EXISTS (
              SELECT 1 FROM practice_project_unit pu
              JOIN sys_org d ON d.id IN <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
              LEFT JOIN sys_org p1 ON p1.id=d.parent_id
              LEFT JOIN sys_org p2 ON p2.id=p1.parent_id
              LEFT JOIN sys_org p3 ON p3.id=p2.parent_id
              WHERE pu.project_id=p.id AND pu.org_id IN (d.id,p1.id,p2.id,p3.id)
            ))
            AND (t.id IS NULL OR COALESCE(t.student_org_id,u.org_id) IN
            <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>)
            </script>
            """)
    long pendingWork(List<Long> classes, long actor, boolean admin);

    // 一次查询所有可见项目的最新提交，不按人数循环发 SQL。学生端不读取同班同学的成果。
    @Select("""
            <script>
            SELECT t.id,t.project_id,t.student_id,u.real_name,t.status,t.created_at,t.checked_at,
                   s.id AS submission_id,s.content,s.created_at AS submitted_at,s.reason,s.reviewed_at,
                   a.hours,a.certificate_no,a.issued_at
            FROM practice_participant t JOIN sys_user u ON u.id=t.student_id
            LEFT JOIN practice_submission s ON s.id=(
              SELECT MAX(v.id) FROM practice_submission v WHERE v.participant_id=t.id)
            LEFT JOIN practice_award a ON a.participant_id=t.id
            WHERE t.project_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            <choose>
              <when test="self != null">AND t.student_id=#{self}</when>
              <otherwise>AND COALESCE(t.student_org_id,u.org_id) IN
                <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
              </otherwise>
            </choose>
            ORDER BY t.id
            </script>
            """)
    List<Participant> participants(List<Long> ids, Long self, List<Long> classes);

    @Select("SELECT p.student_id,COALESCE(p.student_org_id,u.org_id) AS class_id FROM practice_submission s " +
            "JOIN practice_participant p ON p.id=s.participant_id JOIN sys_user u ON u.id=p.student_id WHERE s.id=#{id}")
    FileScope fileScope(long id);

    @Select("<script>SELECT id,original_name AS originalName,file_size AS fileSize,created_at AS createdAt,biz_id AS bizId FROM sys_file WHERE biz_type='PRACTICE_SUBMISSION' AND biz_id IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> ORDER BY id</script>")
    List<SubmissionFile> submissionFiles(List<Long> ids);

    record SubmissionFile(long id, String originalName, long fileSize, LocalDateTime createdAt, long bizId) {}

    @Select(PROJECT + " WHERE p.id=#{id} FOR UPDATE OF p")
    Project lock(long id);

    @Select(PROJECT + " WHERE p.id=#{id}")
    Project find(long id);

    @Select(PROJECT + " WHERE p.checkin_code=#{code}")
    Project byCode(String code);

    @Insert("""
            INSERT INTO practice_project(class_id,scope_org_id,creator_id,leader_id,title,description,requirement,allowed_types,
                mode,hours,issue_certificate,starts_at,ends_at)
            VALUES(#{p.classId},#{scopeOrgId},#{creator},#{leaderId},#{p.title},#{p.description},#{requirement},#{allowedTypes},
                #{mode},#{p.hours},#{issueCertificate},#{p.startsAt},#{p.endsAt})
            """)
    void create(@Param("p") PracticeService.Input p, @Param("scopeOrgId") long scopeOrgId,
                @Param("creator") long creator, @Param("leaderId") long leaderId,
                @Param("requirement") String requirement, @Param("allowedTypes") String allowedTypes,
                @Param("issueCertificate") boolean issueCertificate, @Param("mode") String mode);

    // 只在新增后、同一事务和连接内使用。
    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("""
            UPDATE practice_project SET scope_org_id=#{scopeOrgId},leader_id=#{leaderId},title=#{p.title},
                description=#{p.description},requirement=#{requirement},allowed_types=#{allowedTypes},mode=#{mode},
                hours=#{p.hours},issue_certificate=#{issueCertificate},starts_at=#{p.startsAt},ends_at=#{p.endsAt},
                status='DRAFT',reason=NULL WHERE id=#{id}
            """)
    void update(@Param("id") long id, @Param("p") PracticeService.Input p, @Param("scopeOrgId") long scopeOrgId,
                @Param("leaderId") long leaderId, @Param("requirement") String requirement,
                @Param("allowedTypes") String allowedTypes, @Param("issueCertificate") boolean issueCertificate,
                @Param("mode") String mode);

    @Update("UPDATE practice_project SET status=#{status},reason=#{reason} WHERE id=#{id}")
    void transition(long id, String status, String reason);

    @Update("UPDATE practice_project SET checkin_code=#{code},checkin_code_expires_at=#{expires} WHERE id=#{id}")
    void setCheckinCode(@Param("id") long id, @Param("code") String code, @Param("expires") LocalDateTime expires);

    @Select("SELECT COUNT(*) FROM practice_participant WHERE project_id=#{id} AND status='SUBMITTED'")
    int pending(long id);

    @Insert("INSERT INTO practice_participant(project_id,student_id,student_org_id) VALUES(#{project},#{student},#{orgId})")
    void signup(long project, long student, long orgId);

    record Entry(long id, String status, long studentOrgId) {}

    @Select("SELECT t.id,t.status,COALESCE(t.student_org_id,u.org_id) AS student_org_id " +
            "FROM practice_participant t JOIN sys_user u ON u.id=t.student_id " +
            "WHERE t.project_id=#{project} AND t.student_id=#{student}")
    Entry entry(long project, long student);

    @Update("""
            UPDATE practice_participant SET status=#{status},
            checked_at=IF(#{status}='CHECKED',NOW(),checked_at) WHERE id=#{id}
            """)
    void changeEntry(long id, String status);

    @Insert("INSERT INTO practice_submission(participant_id,content) VALUES(#{id},#{content})")
    void submit(long id, String content);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedSubmissionId();

    @Update("""
            UPDATE practice_submission SET reviewer_id=#{reviewer},reviewed_at=NOW(),reason=#{reason}
            WHERE participant_id=#{id} AND reviewed_at IS NULL
            """)
    int review(long id, long reviewer, String reason);

    @Insert("""
            INSERT INTO practice_award(participant_id,hours,certificate_no)
            VALUES(#{id},#{hours},IF(#{issue},CONCAT('GY-',#{id}),NULL))
            """)
    void award(@Param("id") long id, @Param("hours") BigDecimal hours, @Param("issue") boolean issue);
}