-- 保留项目创建班级；旧项目的 NULL 范围按 class_id 解释，新项目保存明确范围。
ALTER TABLE practice_project
    ADD COLUMN scope_org_id BIGINT NULL AFTER class_id,
    ADD CONSTRAINT fk_practice_scope_org FOREIGN KEY (scope_org_id) REFERENCES sys_org(id),
    ADD INDEX idx_practice_scope_org (scope_org_id, status);
