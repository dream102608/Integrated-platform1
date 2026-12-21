package edu.platform.core.certificate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 统一证书查询：实践证书与课程证书合并为一张只读列表。 */
@Mapper
interface CertificateMapper {
    record Row(String certificateNo, String type, String studentName, String studentNo, String title,
               BigDecimal hours, LocalDateTime issuedAt, Integer score, LocalDateTime revokedAt,
               long orgId, long studentId) {}

    String UNION = """
            SELECT a.certificate_no AS certificate_no,'PRACTICE' AS type,u.real_name AS student_name,
                   u.student_no AS student_no,p.title AS title,a.hours AS hours,a.issued_at AS issued_at,
                   NULL AS score,NULL AS revoked_at,u.org_id AS org_id,u.id AS student_id
            FROM practice_award a JOIN practice_participant pa ON pa.id=a.participant_id
            JOIN practice_project p ON p.id=pa.project_id JOIN sys_user u ON u.id=pa.student_id
            UNION ALL
            SELECT ca.certificate_no,'COURSE',u.real_name,u.student_no,c.title,ca.hours,ca.issued_at,
                   a.objective_score+a.manual_score,ca.revoked_at,u.org_id,u.id
            FROM course_award ca JOIN course_enrollment ce ON ce.id=ca.enrollment_id
            JOIN course c ON c.id=ce.course_id JOIN sys_user u ON u.id=ce.student_id
            LEFT JOIN course_attempt a ON a.id=ca.attempt_id
            """;

    String FILTER = """
            WHERE cert.certificate_no IS NOT NULL
            <choose>
              <when test="selfId != null">AND cert.student_id=#{selfId}</when>
              <otherwise>AND cert.org_id IN
                <foreach collection="orgIds" item="org" open="(" separator="," close=")">#{org}</foreach>
              </otherwise>
            </choose>
            <if test="type != null and type != ''">AND cert.type=#{type}</if>
            <if test="keyword != null and keyword != ''">
              AND (INSTR(cert.certificate_no,#{keyword}) &gt; 0 OR INSTR(cert.student_name,#{keyword}) &gt; 0
                   OR INSTR(IFNULL(cert.student_no,''),#{keyword}) &gt; 0 OR INSTR(cert.title,#{keyword}) &gt; 0)
            </if>
            """;

    @Select("<script>SELECT COUNT(*) FROM (" + UNION + ") cert " + FILTER + "</script>")
    long count(@Param("selfId") Long selfId, @Param("orgIds") List<Long> orgIds,
               @Param("type") String type, @Param("keyword") String keyword);

    @Select("<script>SELECT * FROM (" + UNION + ") cert " + FILTER +
            " ORDER BY cert.issued_at DESC,cert.certificate_no DESC LIMIT #{size} OFFSET #{offset}</script>")
    List<Row> list(@Param("selfId") Long selfId, @Param("orgIds") List<Long> orgIds,
                   @Param("type") String type, @Param("keyword") String keyword,
                   @Param("offset") long offset, @Param("size") int size);

    @Select("SELECT * FROM (" + UNION + ") cert WHERE cert.certificate_no=#{certificateNo} LIMIT 1")
    Row find(String certificateNo);
}