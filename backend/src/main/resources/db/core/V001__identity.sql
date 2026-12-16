-- 先固定本次连接的字符集，避免 UTF-8 脚本被 Latin-1 客户端拆开保存。
SET NAMES utf8mb4;

CREATE TABLE sys_org (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    parent_id BIGINT,
    org_type VARCHAR(16) NOT NULL,
    org_code VARCHAR(64) NOT NULL,
    org_name VARCHAR(100) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE (parent_id, org_code),
    FOREIGN KEY (parent_id) REFERENCES sys_org(id),
    CHECK (org_type IN ('PLATFORM','SCHOOL','COLLEGE','CLASS')),
    CHECK (status IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE sys_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    mobile VARCHAR(11) UNIQUE,
    real_name VARCHAR(100) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    user_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    must_change_password BOOLEAN NOT NULL DEFAULT TRUE,
    auth_version BIGINT NOT NULL DEFAULT 0,
    school_id BIGINT,
    org_id BIGINT NOT NULL,
    student_no VARCHAR(64),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE (school_id, student_no),
    FOREIGN KEY (org_id) REFERENCES sys_org(id),
    FOREIGN KEY (school_id) REFERENCES sys_org(id),
    CHECK (student_no IS NULL OR school_id IS NOT NULL),
    CHECK (user_status IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE sys_role (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    role_code VARCHAR(32) NOT NULL UNIQUE,
    role_name VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CHECK (status IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE sys_user_role (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    scope_org_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, role_id, scope_org_id),
    FOREIGN KEY (user_id) REFERENCES sys_user(id),
    FOREIGN KEY (role_id) REFERENCES sys_role(id),
    FOREIGN KEY (scope_org_id) REFERENCES sys_org(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE sys_audit_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    actor_user_id BIGINT NOT NULL,
    action VARCHAR(40) NOT NULL,
    biz_type VARCHAR(32) NOT NULL,
    biz_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (actor_user_id) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_audit_target ON sys_audit_log (biz_type, biz_id, created_at);

INSERT INTO sys_org (id, org_type, org_code, org_name) VALUES (1,'PLATFORM','ROOT','教学平台');
INSERT INTO sys_role (id, role_code, role_name) VALUES
    (1,'PLATFORM_ADMIN','平台超级管理员'),
    (2,'SCHOOL_ADMIN','学校管理员'),
    (3,'COLLEGE_ADMIN','学院管理员'),
    (4,'TEACHER','班级教师'),
    (5,'STUDENT','学生');
