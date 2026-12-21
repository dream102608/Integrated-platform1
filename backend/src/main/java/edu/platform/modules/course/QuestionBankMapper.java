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
                        @JsonRawValue String choices, String answer, int defaultPoints, LocalDateTime createdAt) {}
    record Owned(long id, Long ownerOrgId, Long courseId, long creatorId, String status) {}

    @Select("<script>SELECT id,owner_org_id AS ownerOrgId,course_id AS courseId,creator_id AS creatorId,type,prompt,choices,answer, " +
            "default_points AS defaultPoints,created_at AS createdAt FROM course_question_bank " +
            "WHERE status='ACTIVE' AND ((owner_org_id IS NULL AND course_id IS NULL) OR owner_org_id IN " +
            "<foreach collection='scope' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "<if test='courseId != null'>OR course_id=#{courseId}</if>) " +
            "ORDER BY owner_org_id,id DESC LIMIT 1000</script>")
    List<BankQuestion> list(@Param("scope") List<Long> scope, @Param("courseId") Long courseId);

    @Select("SELECT id,owner_org_id AS ownerOrgId,course_id AS courseId,creator_id AS creatorId,status FROM course_question_bank WHERE id=#{id}")
    Owned owned(long id);

    @Insert("INSERT IGNORE INTO course_question_bank(owner_org_id,course_id,creator_id,type,prompt,choices,answer,default_points,content_hash) " +
            "VALUES(#{owner},#{courseId},#{creator},#{type},#{prompt},#{choices},#{answer},#{points},#{hash})")
    int insert(@Param("owner") Long ownerOrgId, @Param("courseId") Long courseId,
               @Param("creator") long creatorId, @Param("type") String type,
               @Param("prompt") String prompt, @Param("choices") String choices, @Param("answer") String answer,
               @Param("points") int points, @Param("hash") String hash);

    @Update("UPDATE course_question_bank SET type=#{type},prompt=#{prompt},choices=#{choices},answer=#{answer}, " +
            "default_points=#{points},content_hash=#{hash} WHERE id=#{id} AND status='ACTIVE'")
    int update(@Param("id") long id, @Param("type") String type, @Param("prompt") String prompt,
               @Param("choices") String choices, @Param("answer") String answer,
               @Param("points") int points, @Param("hash") String hash);

    @Update("UPDATE course_question_bank SET status='DISABLED' WHERE id=#{id} AND status='ACTIVE'")
    int disable(long id);
}
