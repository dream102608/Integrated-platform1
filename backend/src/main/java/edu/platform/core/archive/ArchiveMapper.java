package edu.platform.core.archive;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 学生公益档案只读查询：跨表汇总实践、第三方与课程数据，不修改任何业务表。 */
@Mapper
interface ArchiveMapper {
    record Profile(long id, String realName, String username, String studentNo, String schoolStatus,
                   long orgId, String className, String collegeName, String schoolName,
                   String major, String grade, Integer enrollmentYear) {}
    record StudentRow(long id, String realName, String studentNo, String schoolStatus,
                      long orgId, String className, String collegeName, String schoolName,
                      BigDecimal practiceHours, BigDecimal externalHours, BigDecimal courseHours,
                      long practiceCount, long courseCount) {}
    record PracticeRecord(long id, String title, BigDecimal hours, LocalDateTime issuedAt, String certificateNo) {}
    record ExternalRecord(long id, String activityName, String externalSource, BigDecimal hours, LocalDateTime completedAt) {}
    record CourseRecord(long id, String title, BigDecimal hours, LocalDateTime issuedAt, String certificateNo,
                        Integer score, LocalDateTime revokedAt) {}

    String FROM = """
            FROM sys_user u
            JOIN sys_org c ON c.id=u.org_id
            LEFT JOIN sys_org co ON co.id=c.parent_id
            LEFT JOIN sys_org sc ON sc.id=co.parent_id
            WHERE EXISTS (SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id
                          WHERE ur.user_id=u.id AND r.role_code='STUDENT')
              AND u.org_id IN
            <foreach collection="orgIds" item="org" open="(" separator="," close=")">#{org}</foreach>
            """;

    String KEYWORD = """
            <if test="keyword != null and keyword != ''">
              AND (INSTR(u.real_name,#{keyword}) &gt; 0 OR INSTR(u.username,#{keyword}) &gt; 0
                   OR INSTR(IFNULL(u.student_no,''),#{keyword}) &gt; 0)
            </if>
            """;

    @Select("<script>SELECT COUNT(*) " + FROM + KEYWORD + "</script>")
    long countStudents(@Param("orgIds") List<Long> orgIds, @Param("keyword") String keyword);

    @Select("<script>SELECT u.id,u.real_name,u.student_no,u.school_status,u.org_id,c.org_name AS class_name," +
            "COALESCE(co.org_name,'') AS college_name,COALESCE(sc.org_name,'') AS school_name," +
            "(SELECT COALESCE(SUM(a.hours),0) FROM practice_award a JOIN practice_participant p ON p.id=a.participant_id WHERE p.student_id=u.id) AS practice_hours," +
            "(SELECT COALESCE(SUM(e.hours),0) FROM practice_external_hours e WHERE e.student_id=u.id AND e.status='ACTIVE' AND e.approval_status='APPROVED') AS external_hours," +
            "(SELECT COALESCE(SUM(ca.hours),0) FROM course_award ca JOIN course_enrollment ce ON ce.id=ca.enrollment_id WHERE ce.student_id=u.id AND ca.revoked_at IS NULL) AS course_hours," +
            "(SELECT COUNT(*) FROM practice_award a JOIN practice_participant p ON p.id=a.participant_id WHERE p.student_id=u.id) AS practice_count," +
            "(SELECT COUNT(*) FROM course_award ca JOIN course_enrollment ce ON ce.id=ca.enrollment_id WHERE ce.student_id=u.id AND ca.revoked_at IS NULL) AS course_count " +
            FROM + KEYWORD + " ORDER BY u.id LIMIT #{size} OFFSET #{offset}</script>")
    List<StudentRow> students(@Param("orgIds") List<Long> orgIds, @Param("keyword") String keyword,
                             @Param("offset") long offset, @Param("size") int size);

    @Select("""
            SELECT u.id,u.real_name,u.username,u.student_no,u.school_status,u.org_id,
                   c.org_name AS class_name,COALESCE(co.org_name,'') AS college_name,COALESCE(sc.org_name,'') AS school_name,
                   u.major,u.grade,u.enrollment_year
            FROM sys_user u JOIN sys_org c ON c.id=u.org_id
            LEFT JOIN sys_org co ON co.id=c.parent_id
            LEFT JOIN sys_org sc ON sc.id=co.parent_id
            WHERE u.id=#{id}
            """)
    Profile profile(long id);

    @Select("""
            SELECT a.participant_id AS id,p.title,a.hours,a.issued_at,a.certificate_no
            FROM practice_award a JOIN practice_participant pa ON pa.id=a.participant_id
            JOIN practice_project p ON p.id=pa.project_id
            WHERE pa.student_id=#{student} ORDER BY a.issued_at DESC,a.participant_id DESC
            """)
    List<PracticeRecord> practiceRecords(long student);

    @Select("""
            SELECT id,activity_name,external_source,hours,completed_at
            FROM practice_external_hours WHERE student_id=#{student} AND status='ACTIVE' AND approval_status='APPROVED'
            ORDER BY completed_at DESC,id DESC
            """)
    List<ExternalRecord> externalRecords(long student);

    @Select("""
            SELECT ca.attempt_id AS id,c.title,ca.hours,ca.issued_at,ca.certificate_no,
                   a.objective_score+a.manual_score AS score,ca.revoked_at
            FROM course_award ca JOIN course_enrollment ce ON ce.id=ca.enrollment_id
            JOIN course c ON c.id=ce.course_id LEFT JOIN course_attempt a ON a.id=ca.attempt_id
            WHERE ce.student_id=#{student} ORDER BY ca.issued_at DESC,ca.attempt_id DESC
            """)
    List<CourseRecord> courseRecords(long student);
}