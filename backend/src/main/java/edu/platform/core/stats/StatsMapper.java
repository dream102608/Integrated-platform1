package edu.platform.core.stats;

import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 统计报表只读查询，按选中的组织子树汇总实践与课程数据。 */
@Mapper
interface StatsMapper {
    record ProjectCounts(long projectTotal, long published, long archived) {}
    record AwardStats(long resultCount, BigDecimal resultHours, long coveredStudents) {}
    record CourseCounts(long total, long openCount) {}
    record EnrollStats(long enrollCount, long startedCount) {}
    record CourseAwardStats(long certificates, BigDecimal courseHours) {}
    record AttemptStats(long examCount, long publishedCount, long passedCount, BigDecimal avgScore) {}
    record NameValue(String name, BigDecimal value) {}
    record Monthly(String month, BigDecimal value, long count) {}

    @Select("<script>SELECT COUNT(*) AS project_total," +
            "COALESCE(SUM(CASE WHEN status='PUBLISHED' THEN 1 ELSE 0 END),0) AS published," +
            "COALESCE(SUM(CASE WHEN status='ARCHIVED' THEN 1 ELSE 0 END),0) AS archived " +
            "FROM practice_project WHERE class_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    ProjectCounts projectCounts(@Param("ids") List<Long> ids);

    @Select("<script>SELECT COUNT(*) AS result_count,COALESCE(SUM(a.hours),0) AS result_hours," +
            "COUNT(DISTINCT p.student_id) AS covered_students " +
            "FROM practice_award a JOIN practice_participant p ON p.id=a.participant_id " +
            "JOIN practice_project pr ON pr.id=p.project_id WHERE pr.class_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    AwardStats awardStats(@Param("ids") List<Long> ids);

    @Select("<script>SELECT COALESCE(SUM(e.hours),0) FROM practice_external_hours e " +
            "JOIN sys_user u ON u.id=e.student_id WHERE e.status='ACTIVE' AND e.approval_status='APPROVED' AND u.org_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    BigDecimal externalHours(@Param("ids") List<Long> ids);

    @Select("<script>SELECT COUNT(*) FROM sys_user u WHERE u.school_status='IN_SCHOOL' AND u.org_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "AND EXISTS (SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id " +
            "WHERE ur.user_id=u.id AND r.role_code='STUDENT')</script>")
    long studentCount(@Param("ids") List<Long> ids);

    @Select("<script>SELECT COALESCE(college.org_name,'未分学院') AS name,COALESCE(SUM(a.hours),0) AS value " +
            "FROM practice_award a JOIN practice_participant p ON p.id=a.participant_id " +
            "JOIN sys_org c ON c.id=COALESCE(p.student_org_id,(SELECT u.org_id FROM sys_user u WHERE u.id=p.student_id)) " +
            "LEFT JOIN sys_org college ON college.id=c.parent_id WHERE c.id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "GROUP BY COALESCE(college.org_name,'未分学院') ORDER BY value DESC LIMIT 10</script>")
    List<NameValue> collegeRanking(@Param("ids") List<Long> ids);

    @Select("<script>SELECT DATE_FORMAT(a.issued_at,'%Y-%m') AS month,COALESCE(SUM(a.hours),0) AS value,COUNT(*) AS count " +
            "FROM practice_award a JOIN practice_participant p ON p.id=a.participant_id " +
            "JOIN practice_project pr ON pr.id=p.project_id WHERE pr.class_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "GROUP BY DATE_FORMAT(a.issued_at,'%Y-%m') ORDER BY month DESC LIMIT 12</script>")
    List<Monthly> monthly(@Param("ids") List<Long> ids);

    @Select("<script>SELECT COUNT(*) AS total," +
            "COALESCE(SUM(CASE WHEN status='OPEN' THEN 1 ELSE 0 END),0) AS open_count " +
            "FROM course WHERE class_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    CourseCounts courseCounts(@Param("ids") List<Long> ids);

    @Select("<script>SELECT COUNT(*) AS enroll_count," +
            "COUNT(DISTINCT CASE WHEN EXISTS (SELECT 1 FROM course_progress cp WHERE cp.enrollment_id=e.id) " +
            "THEN e.id END) AS started_count FROM course_enrollment e JOIN course c ON c.id=e.course_id " +
            "WHERE c.class_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    EnrollStats enrollStats(@Param("ids") List<Long> ids);

    @Select("<script>SELECT COUNT(*) AS certificates,COALESCE(SUM(ca.hours),0) AS course_hours " +
            "FROM course_award ca JOIN course_enrollment e ON e.id=ca.enrollment_id " +
            "JOIN course c ON c.id=e.course_id WHERE ca.revoked_at IS NULL AND c.class_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    CourseAwardStats courseAwardStats(@Param("ids") List<Long> ids);

    @Select("<script>SELECT COUNT(*) AS exam_count," +
            "COALESCE(SUM(CASE WHEN a.published_at IS NOT NULL THEN 1 ELSE 0 END),0) AS published_count," +
            "COALESCE(SUM(CASE WHEN a.published_at IS NOT NULL AND a.objective_score+a.manual_score>=c.pass_score THEN 1 ELSE 0 END),0) AS passed_count," +
            "COALESCE(AVG(CASE WHEN a.published_at IS NOT NULL THEN a.objective_score+a.manual_score END),0) AS avg_score " +
            "FROM course_attempt a JOIN course_enrollment e ON e.id=a.enrollment_id " +
            "JOIN course c ON c.id=e.course_id WHERE c.class_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    AttemptStats attemptStats(@Param("ids") List<Long> ids);
}