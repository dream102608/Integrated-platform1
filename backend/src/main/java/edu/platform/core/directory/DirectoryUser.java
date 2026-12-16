package edu.platform.core.directory;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 仅供 MyBatis-Plus 写入账号。启用状态、首次改密标志和版本号沿用 V001 默认值；
 * 自增主键由 insert 回填，用于同一事务内的授权及审计。
 */
@TableName("sys_user")
class DirectoryUser {
    @TableId(type = IdType.AUTO)
    Long id;
    String username;
    String realName;
    String mobile;
    @TableField(select = false)
    String passwordHash;
    Long schoolId;
    Long orgId;
    String studentNo;
    String schoolStatus;
}
