CREATE TABLE sys_notification (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    category VARCHAR(32) NOT NULL,
    title VARCHAR(120) NOT NULL,
    message VARCHAR(500) NOT NULL,
    biz_type VARCHAR(32),
    biz_id BIGINT,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at DATETIME,
    FOREIGN KEY (user_id) REFERENCES sys_user(id),
    INDEX idx_notification_inbox (user_id, read_at, id),
    CHECK (category IN ('PRACTICE','COURSE','SYSTEM'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
