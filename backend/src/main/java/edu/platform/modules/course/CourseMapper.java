package edu.platform.modules.course;

import com.fasterxml.jackson.annotation.JsonRawValue;
import edu.platform.core.modules.ModuleEntry.Summary;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface CourseMapper {
    record Course(long id, long classId, String className, long schoolId, long creatorId, String title,
                  String description, BigDecimal hours, int passScore, String status, String reason,
                  String coverUrl, String category, String teacherName, String institution, String leaderName,
                  String rules, boolean recommended, int version) {}
    record SchoolRef(long id, String name) {}
    record Lesson(long id, long courseId, String chapter, String title, String url, String materialUrl,
                  int duration, boolean required) {}
    // choices / answers 只写入服务端序列化过的 JSON 数组，返回时避免再包一层字符串。
    record Question(long id, long courseId, String type, String prompt, @JsonRawValue String options,
                    String answer, int points) {}
    record Enrollment(long id, long courseId, long studentId, String studentName, BigDecimal awardedHours,
                      String certificateNo, LocalDateTime issuedAt) {}
    record Progress(long enrollmentId, long lessonId, int position, int watched) {}
    record Attempt(long id, long enrollmentId, @JsonRawValue String answers, Integer objectiveScore,
                   Integer manualScore, LocalDateTime submittedAt, LocalDateTime publishedAt,
                   LocalDateTime savedAt, Long savedBy,
                   LocalDateTime withdrawnAt, String withdrawReason) {}
    record GradedItem(long questionId, int score) {}
    record ScoreChange(long id, long attemptId, long actorId, String actorName, Integer beforeScore,
                       int afterScore, String reason, LocalDateTime createdAt) {}
    record MaterialScope(long classId, long schoolId, long creatorId, String status) {}
    record Material(long id, String originalName, long fileSize, LocalDateTime createdAt, long courseId) {}

    String HEADER = """
            SELECT c.id,c.class_id,g.org_name,c.school_id,c.creator_id,c.title,c.description,
                   c.hours,c.pass_score,c.status,c.reason,c.cover_url,c.category,c.teacher_name,
                   c.institution,c.leader_name,c.rules,c.recommended,c.version
            FROM course c JOIN sys_org g ON g.id=c.class_id
            """;
    String IDS = "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>";
    String SCOPE = "<foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach>";

    // 有待评阅答卷时，下一步由教师处理。撤回后 valid_enrollment 变为 NULL，
    // 已作废时长不再显示，学生重新获得学习/重考待办。
    @Select("""
            SELECT COUNT(CASE WHEN u.school_status='IN_SCHOOL' AND u.org_id=#{classId}
                               AND a.valid_enrollment IS NULL AND NOT EXISTS (
                                 SELECT 1 FROM course_attempt t
                                 WHERE t.enrollment_id=e.id AND t.published_at IS NULL)
                               THEN 1 END),
                   COALESCE(SUM(a.hours),0), COUNT(a.valid_enrollment)
            FROM course_enrollment e JOIN sys_user u ON u.id=e.student_id
            JOIN course c ON c.id=e.course_id AND c.status='OPEN'
              AND (c.school_id=u.school_id OR EXISTS (
                SELECT 1 FROM course_school cs WHERE cs.course_id=c.id AND cs.school_id=u.school_id))
            LEFT JOIN course_award a ON a.valid_enrollment=e.id
            WHERE e.student_id=#{actor}
            """)
    Summary studentSummary(long actor, long classId);

    // 课程和答卷分别限域。全校开放不意味着授课教师可以评阅其他班级。
    // 与管理列表一致，兼任教师本人选修的课程整体排除。
    @Select("<script>" + """
            SELECT COUNT(DISTINCT CASE
                     WHEN #{admin} AND c.status='PENDING' AND c.creator_id != #{actor} THEN c.id
                     WHEN #{canOpen} AND c.status='PUBLISHED' THEN c.id END)
                 + COUNT(CASE WHEN u.org_id IN
            """ + SCOPE + """
                       THEN t.id END)
            FROM course c
            LEFT JOIN course_enrollment e ON e.course_id=c.id AND c.status='OPEN'
            LEFT JOIN course_attempt t ON t.enrollment_id=e.id AND t.published_at IS NULL
            LEFT JOIN sys_user u ON u.id=e.student_id
            WHERE NOT EXISTS (SELECT 1 FROM course_enrollment mine
                              WHERE mine.course_id=c.id AND mine.student_id=#{actor})
              AND c.class_id IN
            """ + SCOPE + "</script>")
    long pendingWork(List<Long> scope, long actor, boolean admin, boolean canOpen);

    @Select("<script>" + HEADER + """
            <choose>
              <when test="self != null">
                WHERE c.status='OPEN' AND (c.school_id=(SELECT school_id FROM sys_user WHERE id=#{self})
                  OR EXISTS (SELECT 1 FROM course_school cs WHERE cs.course_id=c.id
                             AND cs.school_id=(SELECT school_id FROM sys_user WHERE id=#{self})))
              </when>
              <otherwise>
                WHERE NOT EXISTS (SELECT 1 FROM course_enrollment mine
                                  WHERE mine.course_id=c.id AND mine.student_id=#{actorId})
                  AND c.class_id IN
            """ + SCOPE + "</otherwise></choose> ORDER BY c.id DESC</script>")
    List<Course> courses(List<Long> scope, Long self, long actorId);

    @Select(HEADER + " WHERE c.id=#{id} FOR UPDATE OF c")
    Course lock(long id);

    @Select("SELECT class_id,school_id,creator_id,status FROM course WHERE id=#{id}")
    MaterialScope materialScope(long id);

    @Select("SELECT id,org_name AS name FROM sys_org WHERE org_type='SCHOOL' AND status='ACTIVE' ORDER BY id")
    List<SchoolRef> activeSchools();

    @Select("SELECT cs.school_id AS id,o.org_name AS name FROM course_school cs JOIN sys_org o ON o.id=cs.school_id " +
            "WHERE cs.course_id=#{id} ORDER BY cs.school_id")
    List<SchoolRef> openedSchools(long id);

    @Select("SELECT COUNT(*) FROM course_school WHERE course_id=#{courseId} AND school_id=#{schoolId}")
    int schoolOpened(long courseId, long schoolId);

    @Insert("INSERT IGNORE INTO course_school(course_id,school_id,opened_by) VALUES(#{courseId},#{schoolId},#{actor})")
    int addSchool(long courseId, long schoolId, long actor);

    @Delete("DELETE FROM course_school WHERE course_id=#{courseId} AND school_id=#{schoolId}")
    int removeSchool(long courseId, long schoolId);

    @Select("<script>SELECT id,original_name AS originalName,file_size AS fileSize,created_at AS createdAt,biz_id AS courseId " +
            "FROM sys_file WHERE biz_type='COURSE_MATERIAL' AND biz_id IN " + IDS + " ORDER BY id</script>")
    List<Material> materials(@Param("ids") List<Long> ids);

    @Insert("""
            INSERT INTO course(class_id,school_id,creator_id,title,description,hours,pass_score,
              cover_url,category,teacher_name,institution,leader_name,rules,recommended)
            VALUES(#{c.classId},#{school},#{creator},#{c.title},#{c.description},#{c.hours},#{c.passScore},
              #{c.coverUrl},#{c.category},#{c.teacherName},#{c.institution},#{c.leaderName},#{c.rules},#{c.recommended})
            """)
    void create(CourseService.Input c, long school, long creator);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("""
            UPDATE course SET title=#{c.title},description=#{c.description},hours=#{c.hours},
            pass_score=#{c.passScore},cover_url=#{c.coverUrl},category=#{c.category},
            teacher_name=#{c.teacherName},institution=#{c.institution},leader_name=#{c.leaderName},
            rules=#{c.rules},recommended=#{c.recommended},version=version+1,
            status='DRAFT',reason=NULL WHERE id=#{id}
            """)
    void edit(long id, CourseService.Input c);

    // 从已有课程复制为新版本草稿；旧课程及其学习记录保持不变。
    @Insert("""
            INSERT INTO course(class_id,school_id,creator_id,title,description,hours,pass_score,
              cover_url,category,teacher_name,institution,leader_name,rules,recommended,version)
            SELECT class_id,school_id,creator_id,title,description,hours,pass_score,
              cover_url,category,teacher_name,institution,leader_name,rules,recommended,version+1
            FROM course WHERE id=#{source}
            """)
    void copyCourse(long source);

    @Insert("""
            INSERT INTO course_lesson(course_id,chapter,title,url,material_url,duration,required)
            SELECT #{target},chapter,title,url,material_url,duration,required FROM course_lesson
            WHERE course_id=#{source} ORDER BY id
            """)
    void copyLessons(long source, long target);

    @Insert("""
            INSERT INTO course_question(course_id,type,prompt,choices,answer,points)
            SELECT #{target},type,prompt,choices,answer,points FROM course_question
            WHERE course_id=#{source} ORDER BY id
            """)
    void copyQuestions(long source, long target);

    // 只可替换未发布草稿的编排；开放后没有删除课时或试题的路径。
    @Delete("DELETE FROM course_lesson WHERE course_id=#{id}")
    void clearLessons(long id);

    @Delete("DELETE FROM course_question WHERE course_id=#{id}")
    void clearQuestions(long id);

    @Insert("""
            INSERT INTO course_lesson(course_id,chapter,title,url,material_url,duration,required)
            VALUES(#{id},#{l.chapter},#{l.title},#{l.url},#{l.materialUrl},#{l.duration},#{l.required})
            """)
    void addLesson(long id, CourseService.LessonInput l);

    @Insert("""
            INSERT INTO course_question(course_id,type,prompt,choices,answer,points)
            VALUES(#{id},#{q.type},#{q.prompt},#{choices},#{q.answer},#{q.points})
            """)
    void addQuestion(long id, CourseService.QuestionInput q, String choices);

    @Update("UPDATE course SET status=#{status},reason=#{reason} WHERE id=#{id}")
    void transition(long id, String status, String reason);

    @Select("<script>SELECT id,course_id,chapter,title,url,material_url,duration,required FROM course_lesson WHERE course_id IN "
            + IDS + " ORDER BY id</script>")
    List<Lesson> lessons(@Param("ids") List<Long> ids);

    @Select("<script>SELECT id,course_id,type,prompt,choices,answer,points FROM course_question WHERE course_id IN "
            + IDS + " ORDER BY id</script>")
    List<Question> questions(@Param("ids") List<Long> ids);

    @Select("""
            <script>
            SELECT e.id,e.course_id,e.student_id,u.real_name,a.hours,a.certificate_no,a.issued_at
            FROM course_enrollment e JOIN sys_user u ON u.id=e.student_id
            LEFT JOIN course_award a ON a.valid_enrollment=e.id
            WHERE e.course_id IN
            """ + IDS + """
            <choose>
              <when test="self != null">AND e.student_id=#{self}</when>
              <otherwise>AND u.org_id IN
            """ + SCOPE + "</otherwise></choose> ORDER BY e.id</script>")
    List<Enrollment> enrollments(List<Long> ids, List<Long> scope, Long self);

    @Insert("INSERT INTO course_enrollment(course_id,student_id) VALUES(#{courseId},#{student})")
    void enroll(long courseId, long student);

    @Select("""
            SELECT id FROM course_enrollment WHERE course_id=#{courseId} AND student_id=#{student}
            """)
    Long enrollment(long courseId, long student);

    @Select("<script>SELECT enrollment_id,lesson_id,resume_position,watched FROM course_progress WHERE enrollment_id IN "
            + IDS + "</script>")
    List<Progress> progress(@Param("ids") List<Long> ids);

    // 使用数据库计时，position 仅用于续播。不能由浏览器提交完整观看时长或完成标志。
    @Select("""
            SELECT COALESCE(TIMESTAMPDIFF(MICROSECOND,last_pulse,NOW(3)),0)
            FROM course_enrollment WHERE id=#{id} AND active_lesson=#{lesson}
            """)
    Long elapsedMicros(long id, long lesson);

    // 已计秒数加回上次采样时间，结转不足半秒的误差；长时间暂停不留存可用额度。
    @Update("""
            UPDATE course_enrollment SET active_lesson=#{lesson},last_pulse=
              IF(#{increment}=0,NOW(3),GREATEST(TIMESTAMPADD(MICROSECOND,-500000,NOW(3)),
                                             TIMESTAMPADD(SECOND,#{increment},last_pulse)))
            WHERE id=#{id}
            """)
    void pulse(long id, long lesson, int increment);

    @Insert("""
            INSERT INTO course_progress(enrollment_id,lesson_id,resume_position,watched)
            VALUES(#{id},#{lesson},#{position},#{watched})
            ON DUPLICATE KEY UPDATE resume_position=#{position},watched=#{watched}
            """)
    void saveProgress(long id, long lesson, int position, int watched);

    @Insert("""
            INSERT INTO course_attempt(enrollment_id,answers,objective_score)
            VALUES(#{enrollment},#{answers},#{score})
            """)
    void attempt(long enrollment, String answers, int score);

    // 最新试卷先返回，历史成绩保留。未发布时学生连客观题小计也不可见。
    @Select("""
            <script>
            SELECT id,enrollment_id,answers,IF(#{hide} AND published_at IS NULL,NULL,objective_score),
                   manual_score,submitted_at,published_at,saved_at,saved_by,withdrawn_at,withdraw_reason
            FROM course_attempt WHERE enrollment_id IN
            """ + IDS + " ORDER BY id DESC</script>")
    List<Attempt> attempts(List<Long> ids, boolean hide);

    record Mark(long enrollmentId, long studentId, long orgId, int objectiveScore, Integer manualScore,
                LocalDateTime savedAt, Long savedBy, LocalDateTime publishedAt) {}

    @Select("""
            SELECT a.enrollment_id,e.student_id,u.org_id,a.objective_score,a.manual_score,
                   a.saved_at,a.saved_by,a.published_at
            FROM course_attempt a JOIN course_enrollment e ON e.id=a.enrollment_id
            JOIN sys_user u ON u.id=e.student_id WHERE a.id=#{attempt} AND e.course_id=#{course}
            """)
    Mark mark(long course, long attempt);

    @Insert("""
            INSERT INTO course_attempt_item(attempt_id,question_id,score,grader_id)
            VALUES(#{attempt},#{question},#{score},#{actor})
            ON DUPLICATE KEY UPDATE score=#{score},grader_id=#{actor},graded_at=NOW()
            """)
    void saveItem(long attempt, long question, int score, long actor);

    @Select("SELECT question_id AS questionId,score FROM course_attempt_item WHERE attempt_id=#{attempt}")
    List<GradedItem> items(long attempt);

    @Update("""
            UPDATE course_attempt SET manual_score=#{score},saved_at=NOW(),saved_by=#{actor}
            WHERE id=#{attempt} AND published_at IS NULL
            """)
    int saveGrading(long attempt, int score, long actor);

    @Update("""
            UPDATE course_attempt SET manual_score=#{score},published_at=NOW(),publisher_id=#{actor}
            WHERE id=#{id} AND published_at IS NULL
            """)
    int publish(long id, int score, long actor);

    @Insert("""
            INSERT INTO course_score_change(attempt_id,actor_id,before_score,after_score,reason)
            VALUES(#{attempt},#{actor},#{before},#{after},#{reason})
            """)
    void scoreChange(long attempt, long actor, Integer before, int after, String reason);

    @Select("""
            SELECT sc.id,sc.attempt_id AS attemptId,sc.actor_id AS actorId,u.real_name AS actorName,
                   sc.before_score AS beforeScore,sc.after_score AS afterScore,sc.reason,sc.created_at AS createdAt
            FROM course_score_change sc JOIN sys_user u ON u.id=sc.actor_id
            WHERE sc.attempt_id=#{attempt} ORDER BY sc.id
            """)
    List<ScoreChange> scoreChanges(long attempt);

    @Insert("""
            INSERT INTO course_award(enrollment_id,attempt_id,hours,certificate_no)
            VALUES(#{enrollment},#{attempt},#{hours},CONCAT('KC-A-',#{attempt}))
            """)
    void award(long enrollment, long attempt, BigDecimal hours);

    @Select("SELECT MAX(id) FROM course_attempt WHERE enrollment_id=#{enrollment}")
    long latest(long enrollment);

    @Update("""
            UPDATE course_attempt SET withdrawn_at=NOW(),withdrawn_by=#{actor},withdraw_reason=#{reason}
            WHERE id=#{attempt} AND published_at IS NOT NULL AND withdrawn_at IS NULL
            """)
    int withdraw(long attempt, long actor, String reason);

    @Update("UPDATE course_award SET revoked_at=NOW() WHERE attempt_id=#{attempt} AND revoked_at IS NULL")
    int revoke(long attempt);
}