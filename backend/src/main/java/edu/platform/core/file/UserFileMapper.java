package edu.platform.core.file;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface UserFileMapper {
    // 列表与上传只返回这四项，禁止把存储标识、摘要等内部信息带给浏览器。
    record FileInfo(long id, String originalName, long fileSize, LocalDateTime createdAt) {}

    // userId 指资料所属用户；管理员代传时，实际上传人另记在 uploader_id。
    record StoredFile(long userId, String originalName, String storageKey, String contentType,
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
            SELECT biz_id AS user_id, original_name, storage_key, content_type, file_size, checksum
            FROM sys_file WHERE biz_type = 'USER' AND id = #{id}
            """)
    StoredFile find(long id);

    @Insert("""
            INSERT INTO sys_file (original_name, storage_key, content_type, file_size, checksum,
                                  uploader_id, biz_type, biz_id)
            VALUES (#{file.originalName}, #{file.storageKey}, #{file.contentType}, #{file.fileSize},
                    #{file.checksum}, #{actorId}, 'USER', #{file.userId})
            """)
    int insert(@Param("file") StoredFile file, @Param("actorId") long actorId);

    // 通过唯一存储标识读取数据库生成的 id 和时间，避免并发上传时取到别人的记录。
    @Select("""
            SELECT id, original_name, file_size, created_at FROM sys_file
            WHERE biz_type = 'USER' AND storage_key = #{storageKey}
            """)
    FileInfo uploaded(String storageKey);

    @Insert("""
            INSERT INTO sys_audit_log (actor_user_id, action, biz_type, biz_id)
            VALUES (#{actorId}, 'FILE_UPLOADED', 'FILE', #{fileId})
            """)
    int audit(@Param("actorId") long actorId, @Param("fileId") long fileId);
}
