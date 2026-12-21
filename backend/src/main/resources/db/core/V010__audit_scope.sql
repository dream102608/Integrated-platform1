-- 留痕查询使用目标组织范围；由各业务写入时明确记录，避免公共层依赖业务表。
ALTER TABLE sys_audit_log
    ADD COLUMN scope_org_id BIGINT NULL AFTER biz_id,
    ADD CONSTRAINT fk_audit_scope_org FOREIGN KEY (scope_org_id) REFERENCES sys_org(id),
    ADD INDEX idx_audit_scope_time (scope_org_id, created_at, id);

-- 历史日志按操作者当时可用的组织范围归档；新日志由各模块写入更精确的目标范围。
UPDATE sys_audit_log l JOIN sys_user u ON u.id=l.actor_user_id
    SET l.scope_org_id=u.org_id WHERE l.scope_org_id IS NULL;
