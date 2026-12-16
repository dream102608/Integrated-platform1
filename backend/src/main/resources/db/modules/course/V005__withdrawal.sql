SET NAMES utf8mb4;
-- 撤回保留原答卷、评分人、成绩和发布时间，不将旧成绩覆盖为 0。
ALTER TABLE course_attempt
    ADD COLUMN withdrawn_at DATETIME,
    ADD COLUMN withdrawn_by BIGINT,
    ADD COLUMN withdraw_reason VARCHAR(500),
    ADD FOREIGN KEY (withdrawn_by) REFERENCES sys_user(id);

-- 旧主键兼作外键索引，先为它建立普通索引，再调整主键。每次考试只有一条发放历史；
-- MySQL 唯一索引允许多个 NULL，因此重考后只约束同一选课最多有一条未撤回的发放。
ALTER TABLE course_award ADD INDEX idx_award_history (enrollment_id);
ALTER TABLE course_award
    DROP PRIMARY KEY,
    ADD PRIMARY KEY (attempt_id),
    ADD COLUMN revoked_at DATETIME,
    ADD COLUMN valid_enrollment BIGINT
        GENERATED ALWAYS AS (IF(revoked_at IS NULL,enrollment_id,NULL)) STORED,
    ADD UNIQUE KEY uq_course_valid_award (valid_enrollment);
