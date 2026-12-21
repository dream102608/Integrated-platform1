-- 第三方实践时长按批次留痕；只有校验通过且未重复的行生成有效档案记录。
CREATE TABLE practice_import_batch (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    operator_id BIGINT NOT NULL,
    scope_org_id BIGINT NOT NULL,
    source_file_id BIGINT,
    file_name VARCHAR(255) NOT NULL,
    total_count INT NOT NULL DEFAULT 0,
    success_count INT NOT NULL DEFAULT 0,
    failed_count INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (operator_id) REFERENCES sys_user(id),
    FOREIGN KEY (scope_org_id) REFERENCES sys_org(id),
    FOREIGN KEY (source_file_id) REFERENCES sys_file(id),
    INDEX idx_practice_import_scope (scope_org_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE practice_external_hours (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    batch_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    student_org_id BIGINT NOT NULL,
    external_source VARCHAR(80) NOT NULL,
    external_key VARCHAR(120) NOT NULL,
    activity_name VARCHAR(200) NOT NULL,
    hours DECIMAL(6,2) NOT NULL,
    completed_at DATETIME NOT NULL,
    imported_by BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (batch_id) REFERENCES practice_import_batch(id),
    FOREIGN KEY (student_id) REFERENCES sys_user(id),
    FOREIGN KEY (student_org_id) REFERENCES sys_org(id),
    FOREIGN KEY (imported_by) REFERENCES sys_user(id),
    UNIQUE KEY uq_practice_external_source (external_source, external_key),
    INDEX idx_practice_external_student (student_id, status, completed_at),
    CHECK (hours > 0),
    CHECK (status IN ('ACTIVE','REVOKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE practice_import_row (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    batch_id BIGINT NOT NULL,
    row_no INT NOT NULL,
    student_id BIGINT,
    external_source VARCHAR(80),
    external_key VARCHAR(120),
    activity_name VARCHAR(200),
    hours DECIMAL(6,2),
    row_status VARCHAR(16) NOT NULL,
    error_message VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (batch_id) REFERENCES practice_import_batch(id),
    FOREIGN KEY (student_id) REFERENCES sys_user(id),
    UNIQUE KEY uq_practice_import_row (batch_id, row_no),
    CHECK (row_status IN ('IMPORTED','FAILED','DUPLICATE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
