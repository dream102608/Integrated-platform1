package edu.platform.modules.practice;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface PracticeImportMapper {
    record Batch(long id, long operatorId, long scopeOrgId, String batchType, String batchStatus,
                 Long sourceFileId, String fileName, int totalCount, int successCount, int failedCount,
                 LocalDateTime createdAt) {}
    record ImportRow(long id, int rowNo, Long studentId, String externalSource, String externalKey,
                     String activityName, BigDecimal hours, String rowStatus, String errorMessage) {}
    record Student(long id, long orgId) {}
    record ExternalHour(long id, long studentId, String studentName, String studentNo, String activityName,
                        String externalSource, String externalKey, String entryType, BigDecimal hours,
                        LocalDateTime completedAt, LocalDateTime importedAt, String fileName) {}

    @Insert("INSERT INTO practice_import_batch(operator_id,scope_org_id,file_name,batch_type) " +
            "VALUES(#{operator},#{scope},#{fileName},#{batchType})")
    int createBatch(@Param("operator") long operator, @Param("scope") long scope,
                    @Param("fileName") String fileName, @Param("batchType") String batchType);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedBatchId();

    @Update("UPDATE practice_import_batch SET source_file_id=#{fileId},total_count=#{total},success_count=#{success}," +
            "failed_count=#{failed} WHERE id=#{id}")
    int finishBatch(@Param("id") long id, @Param("fileId") Long fileId, @Param("total") int total,
                    @Param("success") int success, @Param("failed") int failed);

    @Update("UPDATE practice_import_batch SET total_count=#{total},success_count=#{success},failed_count=#{failed} WHERE id=#{id}")
    int updateBatchCounts(@Param("id") long id, @Param("total") int total, @Param("success") int success,
                          @Param("failed") int failed);

    @Update("UPDATE practice_import_batch SET batch_status='REVOKED' WHERE id=#{id} AND batch_status='ACTIVE'")
    int revokeBatch(long id);

    @Update("UPDATE practice_external_hours SET status='REVOKED' WHERE batch_id=#{batchId} AND status='ACTIVE'")
    int revokeBatchRecords(long batchId);

    @Select("<script>SELECT id,org_id AS orgId FROM sys_user WHERE student_no=#{studentNo} AND user_status='ACTIVE' " +
            "AND school_status='IN_SCHOOL' AND org_id IN " +
            "<foreach collection='orgIds' item='org' open='(' separator=',' close=')'>#{org}</foreach></script>")
    List<Student> students(@Param("studentNo") String studentNo, @Param("orgIds") List<Long> orgIds);

    @Insert("INSERT IGNORE INTO practice_external_hours(batch_id,student_id,student_org_id,external_source,external_key," +
            "entry_type,activity_name,hours,completed_at,imported_by,approval_status,submitted_by) " +
            "VALUES(#{batch},#{student},#{studentOrg},#{source},#{key},#{entryType},#{name},#{hours},#{completedAt}," +
            "#{operator},#{approval},#{operator})")
    int insertExternal(@Param("batch") long batch, @Param("student") long student, @Param("studentOrg") long studentOrg,
                       @Param("source") String source, @Param("key") String key, @Param("entryType") String entryType,
                       @Param("name") String name, @Param("hours") BigDecimal hours,
                       @Param("completedAt") LocalDateTime completedAt, @Param("operator") long operator,
                       @Param("approval") String approval);

    @Insert("INSERT INTO practice_import_row(batch_id,row_no,student_id,external_source,external_key,activity_name,hours,row_status,error_message) " +
            "VALUES(#{batch},#{rowNo},#{student},#{source},#{key},#{name},#{hours},#{status},#{error})")
    int insertRow(@Param("batch") long batch, @Param("rowNo") int rowNo, @Param("student") Long student,
                  @Param("source") String source, @Param("key") String key, @Param("name") String name,
                  @Param("hours") BigDecimal hours, @Param("status") String status, @Param("error") String error);

    @Select("<script>SELECT b.id,b.operator_id AS operatorId,b.scope_org_id AS scopeOrgId," +
            "b.batch_type AS batchType,b.batch_status AS batchStatus,b.source_file_id AS sourceFileId, " +
            "b.file_name AS fileName,b.total_count AS totalCount,b.success_count AS successCount, " +
            "b.failed_count AS failedCount,b.created_at AS createdAt FROM practice_import_batch b " +
            "WHERE b.scope_org_id IN <foreach collection='orgIds' item='org' open='(' separator=',' close=')'>#{org}</foreach> " +
            "ORDER BY b.id DESC LIMIT 200</script>")
    List<Batch> batches(@Param("orgIds") List<Long> orgIds);

    @Select("<script>SELECT b.id,b.operator_id AS operatorId,b.scope_org_id AS scopeOrgId," +
            "b.batch_type AS batchType,b.batch_status AS batchStatus,b.source_file_id AS sourceFileId, " +
            "b.file_name AS fileName,b.total_count AS totalCount,b.success_count AS successCount, " +
            "b.failed_count AS failedCount,b.created_at AS createdAt FROM practice_import_batch b " +
            "WHERE b.id=#{id} AND b.scope_org_id IN " +
            "<foreach collection='orgIds' item='org' open='(' separator=',' close=')'>#{org}</foreach></script>")
    Batch batch(@Param("id") long id, @Param("orgIds") List<Long> orgIds);

    @Select("SELECT id,row_no AS rowNo,student_id AS studentId,external_source AS externalSource,external_key AS externalKey, " +
            "activity_name AS activityName,hours,row_status AS rowStatus,error_message AS errorMessage " +
            "FROM practice_import_row WHERE batch_id=#{batch} ORDER BY row_no")
    List<ImportRow> rows(long batch);

    @Select("<script>SELECT h.id,h.student_id AS studentId,u.real_name AS studentName,u.student_no AS studentNo, " +
            "h.activity_name AS activityName,h.external_source AS externalSource,h.external_key AS externalKey, " +
            "h.entry_type AS entryType,h.hours,h.completed_at AS completedAt,h.created_at AS importedAt,b.file_name AS fileName " +
            "FROM practice_external_hours h JOIN sys_user u ON u.id=h.student_id " +
            "JOIN practice_import_batch b ON b.id=h.batch_id " +
            "WHERE h.status='ACTIVE' AND h.approval_status='APPROVED' " +
            "<choose><when test='self != null'>AND h.student_id=#{self}</when><otherwise>AND h.student_org_id IN " +
            "<foreach collection='orgIds' item='org' open='(' separator=',' close=')'>#{org}</foreach></otherwise></choose> " +
            "ORDER BY h.completed_at DESC,h.id DESC LIMIT 5000</script>")
    List<ExternalHour> externalHours(@Param("self") Long self, @Param("orgIds") List<Long> orgIds);

    @Select("SELECT COALESCE(SUM(h.hours),0) FROM practice_external_hours h " +
            "WHERE h.student_id=#{student} AND h.status='ACTIVE' AND h.approval_status='APPROVED'")
    BigDecimal externalHoursTotal(long student);

    @Select("SELECT scope_org_id FROM practice_import_batch WHERE id=#{batchId}")
    Long batchScope(long batchId);

    @Insert("INSERT INTO sys_audit_log(actor_user_id,action,biz_type,biz_id,scope_org_id) " +
            "VALUES(#{actor},'PRACTICE_HOURS_IMPORTED','PRACTICE_IMPORT',#{batch},#{scope})")
    int audit(@Param("actor") long actor, @Param("batch") long batch, @Param("scope") long scope);
}