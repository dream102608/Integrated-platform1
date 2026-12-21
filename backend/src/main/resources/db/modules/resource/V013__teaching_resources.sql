CREATE TABLE teaching_resource (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_org_id BIGINT NOT NULL,
    creator_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    tags VARCHAR(500) NOT NULL DEFAULT '',
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    reason VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (owner_org_id) REFERENCES sys_org(id),
    FOREIGN KEY (creator_id) REFERENCES sys_user(id),
    INDEX idx_resource_scope_status (owner_org_id,status),
    CHECK (status IN ('DRAFT','PENDING','REJECTED','PUBLISHED','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE teaching_resource_review (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    resource_id BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    decision VARCHAR(16) NOT NULL,
    reason VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (resource_id) REFERENCES teaching_resource(id),
    FOREIGN KEY (reviewer_id) REFERENCES sys_user(id),
    CHECK (decision IN ('APPROVED','REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE resource_favorite (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    resource_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_resource_favorite (resource_id,user_id),
    FOREIGN KEY (resource_id) REFERENCES teaching_resource(id),
    FOREIGN KEY (user_id) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE resource_feedback (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    resource_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    rating INT NOT NULL,
    comment VARCHAR(500) NOT NULL DEFAULT '',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_resource_feedback (resource_id,user_id),
    FOREIGN KEY (resource_id) REFERENCES teaching_resource(id),
    FOREIGN KEY (user_id) REFERENCES sys_user(id),
    CHECK (rating BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE resource_usage_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    resource_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    action VARCHAR(16) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (resource_id) REFERENCES teaching_resource(id),
    FOREIGN KEY (user_id) REFERENCES sys_user(id),
    INDEX idx_resource_usage (resource_id,action,created_at),
    CHECK (action IN ('PREVIEW','DOWNLOAD'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- course_id 由可选课程模块提供方校验；resource 模块不依赖课程表或课程服务。
CREATE TABLE teaching_resource_course_link (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    resource_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_resource_course_link (resource_id,course_id),
    FOREIGN KEY (resource_id) REFERENCES teaching_resource(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
