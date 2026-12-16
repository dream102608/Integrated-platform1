SET NAMES utf8mb4;
-- 独立依赖公共表。班级换院时保留班级 ID，管理范围随组织树更新。
CREATE TABLE practice_project (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    class_id BIGINT NOT NULL,
    creator_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    hours DECIMAL(6,2) NOT NULL,
    starts_at DATETIME NOT NULL,
    ends_at DATETIME NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    reason VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (class_id) REFERENCES sys_org(id),
    FOREIGN KEY (creator_id) REFERENCES sys_user(id),
    INDEX idx_practice_scope (class_id,status),
    CHECK (status IN ('DRAFT','PENDING','REJECTED','PUBLISHED','ARCHIVED')),
    CHECK (hours > 0 AND starts_at < ends_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE practice_participant (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'SIGNED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    checked_at DATETIME,
    UNIQUE (project_id,student_id),
    FOREIGN KEY (project_id) REFERENCES practice_project(id),
    FOREIGN KEY (student_id) REFERENCES sys_user(id),
    CHECK (status IN ('SIGNED','CHECKED','SUBMITTED','REJECTED','PASSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 驳回后追加新版本，不覆盖历史成果或审核意见。
CREATE TABLE practice_submission (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    participant_id BIGINT NOT NULL,
    content TEXT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewer_id BIGINT,
    reviewed_at DATETIME,
    reason VARCHAR(500),
    FOREIGN KEY (participant_id) REFERENCES practice_participant(id),
    FOREIGN KEY (reviewer_id) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE practice_award (
    participant_id BIGINT PRIMARY KEY,
    hours DECIMAL(6,2) NOT NULL,
    certificate_no VARCHAR(50) NOT NULL UNIQUE,
    issued_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (participant_id) REFERENCES practice_participant(id),
    CHECK (hours > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
