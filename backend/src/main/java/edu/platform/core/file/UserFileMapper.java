package edu.platform.core.file;

import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface UserFileMapper {
    // userId 指资料所属用户；管理员代传时，实际上传人另记在 uploader_id。
    record StoredFile(long bizId, String bizType, String originalName, String storageKey, String contentType,
                      long fileSize, String checksum) {}

    @Select("SELECT org_id FROM sys_user WHERE id = #{userId}")
    Long ownerOrg(long userId);

    @Select("""
            SELECT id, original_name, file_size, created_at FROM sys_file
            WHERE biz_type = 'USER' AND biz_id = #{userId} ORDER BY id DESC
            """)
    List<FileInfo> list(long userId);

    // 下载只接受文件编号，不接受客户端指定业务类型或所属人。后续业务须另行鉴权。
    @Select("""
            SELECT biz_id, biz_type, original_name, storage_key, content_type, file_size, checksum
            FROM sys_file WHERE id = #{id}
            """)
    StoredFile find(long id);

    @Insert("""
            INSERT INTO sys_file (original_name, storage_key, content_type, file_size, checksum,
                                  uploader_id, biz_type, biz_id)
            VALUES (#{file.originalName}, #{file.storageKey}, #{file.contentType}, #{file.fileSize},
                    #{file.checksum}, #{actorId}, #{file.bizType}, #{file.bizId})
            """)
    int insert(@Param("file") StoredFile file, @Param("actorId") long actorId);

    // 通过唯一存储标识读取数据库生成的 id 和时间，避免并发上传时取到别人的记录。
    @Select("""
            SELECT id, original_name, file_size, created_at FROM sys_file
            WHERE biz_type = #{bizType} AND storage_key = #{storageKey}
            """)
    FileInfo uploaded(@Param("storageKey") String storageKey, @Param("bizType") String bizType);

    @Insert("""
            INSERT INTO sys_audit_log (actor_user_id, action, biz_type, biz_id, scope_org_id)
            SELECT #{actorId}, 'FILE_UPLOADED', 'FILE', #{fileId}, org_id
            FROM sys_user WHERE id=#{actorId}
            """)
    int audit(@Param("actorId") long actorId, @Param("fileId") long fileId);
}
