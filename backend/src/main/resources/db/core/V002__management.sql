SET NAMES utf8mb4;
-- 已部署的 V001 不回写。离校只影响学籍，账号是否能登录仍由 user_status 决定。
ALTER TABLE sys_user
    ADD COLUMN school_status VARCHAR(16) NULL,
    ADD CONSTRAINT chk_school_status CHECK (school_status IN ('IN_SCHOOL', 'LEFT'));
UPDATE sys_user SET school_status = 'IN_SCHOOL' WHERE student_no IS NOT NULL;

-- biz_id 是所属业务记录的主键，不是上传人。下载时必须按 biz_type 重新验证业务访问范围。
CREATE TABLE sys_file (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    original_name VARCHAR(255) NOT NULL,
    storage_key VARCHAR(100) NOT NULL UNIQUE,
    content_type VARCHAR(128) NOT NULL,
    file_size BIGINT NOT NULL,
    checksum CHAR(64) NOT NULL,
    uploader_id BIGINT NOT NULL,
    biz_type VARCHAR(32) NOT NULL,
    biz_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (uploader_id) REFERENCES sys_user(id),
    INDEX idx_file_business (biz_type, biz_id),
    CHECK (file_size > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
