package edu.platform.modules.course;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface QuestionBankMapper {
    record BankQuestion(long id, Long ownerOrgId, Long courseId, long creatorId, String type, String prompt,
                        @JsonRawValue String choices, String answer, String explanation, String difficulty,
                        String tags, String knowledge, String status, int defaultPoints, LocalDateTime createdAt,
                        String ownerName, String courseTitle) {}
    record Owned(long id, Long ownerOrgId, Long courseId, long creatorId, String status) {}

    String COLUMNS = "q.id,q.owner_org_id AS ownerOrgId,q.course_id AS courseId,q.creator_id AS creatorId," +
            "q.type,q.prompt,q.choices,q.answer,q.explanation,q.difficulty,q.tags,q.knowledge,q.status," +
            "q.default_points AS defaultPoints,q.created_at AS createdAt,o.org_name AS ownerName,c.title AS courseTitle " +
            "FROM course_question_bank q LEFT JOIN sys_org o ON o.id=q.owner_org_id LEFT JOIN course c ON c.id=q.course_id ";

    @Select("<script>SELECT " + COLUMNS +
            "WHERE q.status='ACTIVE' AND ((q.owner_org_id IS NULL AND q.course_id IS NULL) OR q.owner_org_id IN " +
            "<foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "<if test='courseId != null'>OR q.course_id=#{courseId}</if>) " +
            "ORDER BY q.owner_org_id,q.id DESC LIMIT 1000</script>")
    List<BankQuestion> list(@Param("scope") List<Long> scope, @Param("courseId") Long courseId);

    @Select("<script>SELECT " + COLUMNS +
            "WHERE ((q.owner_org_id IS NULL AND q.course_id IS NULL) OR q.owner_org_id IN " +
            "<foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "OR q.course_id IN (SELECT id FROM course WHERE creator_id=#{actor})) " +
            "<if test='type != null and type != \"\"'>AND q.type=#{type} </if>" +
            "<if test='difficulty != null and difficulty != \"\"'>AND q.difficulty=#{difficulty} </if>" +
            "<if test='status != null and status != \"\"'>AND q.status=#{status} </if>" +
            "<if test='keyword != null and keyword != \"\"'>AND q.prompt LIKE CONCAT('%',#{keyword},'%') </if>" +
            "ORDER BY q.id DESC LIMIT 1000</script>")
    List<BankQuestion> manageList(@Param("scope") List<Long> scope, @Param("actor") long actor,
                                  @Param("type") String type, @Param("difficulty") String difficulty,
                                  @Param("status") String status, @Param("keyword") String keyword);

    @Select("SELECT id,owner_org_id AS ownerOrgId,course_id AS courseId,creator_id AS creatorId,status FROM course_question_bank WHERE id=#{id}")
    Owned owned(long id);

    @Insert("INSERT IGNORE INTO course_question_bank(owner_org_id,course_id,creator_id,type,prompt,choices,answer," +
            "explanation,difficulty,tags,knowledge,default_points,content_hash) " +
            "VALUES(#{owner},#{courseId},#{creator},#{type},#{prompt},#{choices},#{answer}," +
            "#{explanation},#{difficulty},#{tags},#{knowledge},#{points},#{hash})")
    int insert(@Param("owner") Long ownerOrgId, @Param("courseId") Long courseId,
               @Param("creator") long creatorId, @Param("type") String type,
               @Param("prompt") String prompt, @Param("choices") String choices, @Param("answer") String answer,
               @Param("explanation") String explanation, @Param("difficulty") String difficulty,
               @Param("tags") String tags, @Param("knowledge") String knowledge,
               @Param("points") int points, @Param("hash") String hash);

    @Update("UPDATE course_question_bank SET type=#{type},prompt=#{prompt},choices=#{choices},answer=#{answer}," +
            "explanation=#{explanation},difficulty=#{difficulty},tags=#{tags},knowledge=#{knowledge}," +
            "default_points=#{points},content_hash=#{hash} WHERE id=#{id} AND status='ACTIVE'")
    int update(@Param("id") long id, @Param("type") String type, @Param("prompt") String prompt,
               @Param("choices") String choices, @Param("answer") String answer,
               @Param("explanation") String explanation, @Param("difficulty") String difficulty,
               @Param("tags") String tags, @Param("knowledge") String knowledge,
               @Param("points") int points, @Param("hash") String hash);

    @Update("UPDATE course_question_bank SET status='DISABLED' WHERE id=#{id} AND status='ACTIVE'")
    int disable(long id);

    @Update("UPDATE course_question_bank SET status='ACTIVE' WHERE id=#{id} AND status='DISABLED'")
    int enable(long id);
}