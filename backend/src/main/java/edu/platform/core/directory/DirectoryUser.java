package edu.platform.core.directory;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 仅供 MyBatis-Plus 写入账号。启用状态和版本号沿用 V001 默认值；
 * 管理员分配的密码必须改密，学生通过邀请自设的密码不是初始密码。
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
    boolean mustChangePassword;
    Long schoolId;
    Long orgId;
    String studentNo;
    String schoolStatus;
}
