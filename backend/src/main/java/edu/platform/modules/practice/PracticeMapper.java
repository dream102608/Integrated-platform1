package edu.platform.modules.practice;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import edu.platform.core.modules.ModuleEntry.Summary;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface PracticeMapper {
    record Project(long id, long classId, String className, long creatorId, String title, String description,
                   BigDecimal hours, LocalDateTime startsAt, LocalDateTime endsAt, String status, String reason) {}
    record Participant(long id, long projectId, long studentId, String studentName, String status,
                       LocalDateTime createdAt, LocalDateTime checkedAt, String content, LocalDateTime submittedAt,
                       String reason, LocalDateTime reviewedAt, BigDecimal awardedHours, String certificateNo,
                       LocalDateTime issuedAt) {}

    String PROJECT = """
            SELECT p.id,p.class_id,c.org_name,p.creator_id,p.title,p.description,p.hours,
                   p.starts_at,p.ends_at,p.status,p.reason
            FROM practice_project p JOIN sys_org c ON c.id=p.class_id
            """;

    @Select("<script>" + PROJECT + """
            WHERE p.class_id IN
            <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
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
                            (t.status='SIGNED' AND p.starts_at <= #{now} AND p.ends_at > #{now}))
                       THEN 1 END),
                   COALESCE(SUM(a.hours),0), COUNT(a.participant_id)
            FROM practice_participant t
            JOIN sys_user u ON u.id=t.student_id
            JOIN practice_project p ON p.id=t.project_id
            LEFT JOIN practice_award a ON a.participant_id=t.id
            WHERE t.student_id=#{student} AND p.class_id=#{classId}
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
            WHERE p.class_id IN
            <foreach collection="classes" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    long pendingWork(List<Long> classes, long actor, boolean admin);

    // 一次查询所有可见项目的最新提交，不按人数循环发 SQL。学生端不读取同班同学的成果。
    @Select("""
            <script>
            SELECT t.id,t.project_id,t.student_id,u.real_name,t.status,t.created_at,t.checked_at,
                   s.content,s.created_at AS submitted_at,s.reason,s.reviewed_at,a.hours,a.certificate_no,a.issued_at
            FROM practice_participant t JOIN sys_user u ON u.id=t.student_id
            LEFT JOIN practice_submission s ON s.id=(
              SELECT MAX(v.id) FROM practice_submission v WHERE v.participant_id=t.id)
            LEFT JOIN practice_award a ON a.participant_id=t.id
            WHERE t.project_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            <if test="self != null">AND t.student_id=#{self}</if>
            ORDER BY t.id
            </script>
            """)
    List<Participant> participants(List<Long> ids, Long self);

    @Select(PROJECT + " WHERE p.id=#{id} FOR UPDATE OF p")
    Project lock(long id);

    @Insert("""
            INSERT INTO practice_project(class_id,creator_id,title,description,hours,starts_at,ends_at)
            VALUES(#{p.classId},#{creator},#{p.title},#{p.description},#{p.hours},#{p.startsAt},#{p.endsAt})
            """)
    void create(PracticeService.Input p, long creator);

    // 只在新增后、同一事务和连接内使用。
    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("""
            UPDATE practice_project SET title=#{p.title},description=#{p.description},hours=#{p.hours},
                starts_at=#{p.startsAt},ends_at=#{p.endsAt},status='DRAFT',reason=NULL WHERE id=#{id}
            """)
    void update(long id, PracticeService.Input p);

    @Update("UPDATE practice_project SET status=#{status},reason=#{reason} WHERE id=#{id}")
    void transition(long id, String status, String reason);

    @Select("SELECT COUNT(*) FROM practice_participant WHERE project_id=#{id} AND status='SUBMITTED'")
    int pending(long id);

    @Insert("INSERT INTO practice_participant(project_id,student_id) VALUES(#{project},#{student})")
    void signup(long project, long student);

    record Entry(long id, String status) {}

    @Select("SELECT id,status FROM practice_participant WHERE project_id=#{project} AND student_id=#{student}")
    Entry entry(long project, long student);

    @Update("""
            UPDATE practice_participant SET status=#{status},
            checked_at=IF(#{status}='CHECKED',NOW(),checked_at) WHERE id=#{id}
            """)
    void changeEntry(long id, String status);

    @Insert("INSERT INTO practice_submission(participant_id,content) VALUES(#{id},#{content})")
    void submit(long id, String content);

    @Update("""
            UPDATE practice_submission SET reviewer_id=#{reviewer},reviewed_at=NOW(),reason=#{reason}
            WHERE participant_id=#{id} AND reviewed_at IS NULL
            """)
    int review(long id, long reviewer, String reason);

    @Insert("""
            INSERT INTO practice_award(participant_id,hours,certificate_no)
            VALUES(#{id},#{hours},CONCAT('GY-',#{id}))
            """)
    void award(long id, BigDecimal hours);
}
