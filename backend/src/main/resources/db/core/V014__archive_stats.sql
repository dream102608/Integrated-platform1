SET NAMES utf8mb4;
-- 学生档案补充字段（可为空，旧数据不受影响）
ALTER TABLE sys_user
    ADD COLUMN major VARCHAR(100) NULL,
    ADD COLUMN grade VARCHAR(20) NULL,
    ADD COLUMN enrollment_year SMALLINT NULL;

-- 公益实践区分线上/线下：线上项目报名后直接提交成果，无需签到
ALTER TABLE practice_project
    ADD COLUMN mode VARCHAR(16) NOT NULL DEFAULT 'OFFLINE' AFTER description,
    ADD CONSTRAINT chk_practice_mode CHECK (mode IN ('OFFLINE','ONLINE'));