package edu.platform.core.notification;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface NotificationMapper {
    record Item(long id, String category, String title, String message, String bizType, Long bizId,
                LocalDateTime createdAt, LocalDateTime readAt) {}
    record ReadState(Long id, LocalDateTime readAt) {}

    @Insert("INSERT INTO sys_notification(user_id,category,title,message,biz_type,biz_id) " +
            "VALUES(#{user},#{category},#{title},#{message},#{bizType},#{bizId})")
    int insert(@Param("user") long userId, @Param("category") String category, @Param("title") String title,
               @Param("message") String message, @Param("bizType") String bizType, @Param("bizId") Long bizId);

    @Select("SELECT id,category,title,message,biz_type AS bizType,biz_id AS bizId,created_at AS createdAt,read_at AS readAt " +
            "FROM sys_notification WHERE user_id=#{user} ORDER BY id DESC LIMIT 100")
    List<Item> list(long user);

    @Select("SELECT COUNT(*) FROM sys_notification WHERE user_id=#{user} AND read_at IS NULL")
    long unread(long user);

    @Update("UPDATE sys_notification SET read_at=NOW() WHERE id=#{id} AND user_id=#{user} AND read_at IS NULL")
    int read(@Param("id") long id, @Param("user") long user);

    @Select("SELECT id,read_at AS readAt FROM sys_notification WHERE id=#{id} AND user_id=#{user}")
    ReadState owned(@Param("id") long id, @Param("user") long user);

    @Update("UPDATE sys_notification SET read_at=NOW() WHERE user_id=#{user} AND read_at IS NULL")
    int readAll(long user);
}
