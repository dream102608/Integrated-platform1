SET NAMES utf8mb4;
-- 第二批公益实践增强：项目负责人/完成要求/材料类型/证书开关/多参与单位/签到码/状态时间线，
-- 过程记录、正式成果审核归档，以及线下时长独立审核与第三方导入复核撤回。

ALTER TABLE practice_project
    ADD COLUMN leader_id BIGINT NULL AFTER creator_id,
    ADD COLUMN requirement VARCHAR(1000) NULL AFTER description,
    ADD COLUMN allowed_types VARCHAR(100) NULL AFTER requirement,
    ADD COLUMN issue_certificate TINYINT(1) NOT NULL DEFAULT 1 AFTER hours,
    ADD COLUMN checkin_code VARCHAR(32) NULL AFTER issue_certificate,
    ADD COLUMN checkin_code_expires_at DATETIME NULL AFTER checkin_code,
    ADD CONSTRAINT fk_practice_leader FOREIGN KEY (leader_id) REFERENCES sys_user(id),
    ADD UNIQUE KEY uq_practice_checkin_code (checkin_code);

-- V003 的未命名检查约束在 MySQL 8 中依次命名为 practice_project_chk_1（status）与 _chk_2（hours）。
ALTER TABLE practice_project DROP CHECK practice_project_chk_1;
ALTER TABLE practice_project
    ADD CONSTRAINT chk_practice_status CHECK (status IN ('DRAFT','PENDING','REJECTED','PUBLISHED','ARCHIVED','CANCELLED','TERMINATED'));

-- 项目关闭“是否发放证书”后只登记时长，不生成证书编号。
ALTER TABLE practice_award MODIFY COLUMN certificate_no VARCHAR(50) NULL;

CREATE TABLE practice_project_unit (
    project_id BIGINT NOT NULL,
    org_id BIGINT NOT NULL,
    PRIMARY KEY (project_id, org_id),
    FOREIGN KEY (project_id) REFERENCES practice_project(id),
    FOREIGN KEY (org_id) REFERENCES sys_org(id),
    INDEX idx_practice_unit_org (org_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE practice_timeline (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id BIGINT NOT NULL,
    actor_id BIGINT,
    action VARCHAR(32) NOT NULL,
    detail VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (project_id) REFERENCES practice_project(id),
    FOREIGN KEY (actor_id) REFERENCES sys_user(id),
    INDEX idx_practice_timeline (project_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE practice_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    content TEXT NOT NULL,
    recorded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (project_id) REFERENCES practice_project(id),
    FOREIGN KEY (author_id) REFERENCES sys_user(id),
    INDEX idx_practice_record (project_id, recorded_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE practice_outcome (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    category VARCHAR(32) NOT NULL DEFAULT 'REPORT',
    summary VARCHAR(1000) NOT NULL,
    submitter_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    reviewer_id BIGINT,
    reviewed_at DATETIME,
    reason VARCHAR(500),
    archived_at DATETIME,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (project_id) REFERENCES practice_project(id),
    FOREIGN KEY (submitter_id) REFERENCES sys_user(id),
    FOREIGN KEY (reviewer_id) REFERENCES sys_user(id),
    INDEX idx_practice_outcome (project_id, status),
    CHECK (status IN ('PENDING','APPROVED','REJECTED','ARCHIVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 导入批次区分第三方数据与线下录入；线下时长需独立审核，审核通过才计入汇总。
ALTER TABLE practice_import_batch
    ADD COLUMN batch_type VARCHAR(16) NOT NULL DEFAULT 'EXTERNAL' AFTER scope_org_id,
    ADD COLUMN batch_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' AFTER batch_type,
    ADD CONSTRAINT chk_practice_batch_type CHECK (batch_type IN ('EXTERNAL','OFFLINE')),
    ADD CONSTRAINT chk_practice_batch_status CHECK (batch_status IN ('ACTIVE','REVOKED'));

ALTER TABLE practice_external_hours
    ADD COLUMN entry_type VARCHAR(16) NOT NULL DEFAULT 'EXTERNAL' AFTER external_key,
    ADD COLUMN approval_status VARCHAR(16) NOT NULL DEFAULT 'APPROVED' AFTER status,
    ADD COLUMN submitted_by BIGINT NULL AFTER approval_status,
    ADD COLUMN reviewed_by BIGINT NULL AFTER submitted_by,
    ADD COLUMN reviewed_at DATETIME NULL AFTER reviewed_by,
    ADD COLUMN review_reason VARCHAR(500) NULL AFTER reviewed_at,
    ADD CONSTRAINT fk_practice_ext_submitter FOREIGN KEY (submitted_by) REFERENCES sys_user(id),
    ADD CONSTRAINT fk_practice_ext_reviewer FOREIGN KEY (reviewed_by) REFERENCES sys_user(id),
    ADD CONSTRAINT chk_practice_ext_approval CHECK (approval_status IN ('PENDING','APPROVED','REJECTED')),
    ADD INDEX idx_practice_ext_review (student_org_id, approval_status, status);