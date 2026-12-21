-- 每个课时可选一个 HTTP/HTTPS 资料链接；不影响已有课程和学习进度。
ALTER TABLE course_lesson
    ADD COLUMN material_url VARCHAR(1024) NULL AFTER url;
