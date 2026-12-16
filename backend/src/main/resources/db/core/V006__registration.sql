SET NAMES utf8mb4;
-- 一个校内学号只有一个注册名额。重新签发替换摘要，已使用的记录保留用于追溯。
-- 邀请不是账号：签发时不创建 sys_user，也不能用于密码登录或获取任何业务数据。
CREATE TABLE sys_registration_invite (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    school_id BIGINT NOT NULL,
    class_id BIGINT NOT NULL,
    student_no VARCHAR(64) NOT NULL,
    real_name VARCHAR(100) NOT NULL,
    mobile VARCHAR(11),
    code_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    issuer_grant_id BIGINT,
    expires_at DATETIME NOT NULL,
    used_by BIGINT UNIQUE,
    used_at DATETIME,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE (school_id, student_no),
    FOREIGN KEY (school_id) REFERENCES sys_org(id),
    FOREIGN KEY (class_id) REFERENCES sys_org(id),
    FOREIGN KEY (issuer_grant_id) REFERENCES sys_user_role(id) ON DELETE SET NULL,
    FOREIGN KEY (used_by) REFERENCES sys_user(id),
    CHECK ((used_at IS NULL) = (used_by IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
