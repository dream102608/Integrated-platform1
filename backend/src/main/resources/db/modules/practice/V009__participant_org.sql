-- 保存报名时班级，旧参与记录的 NULL 按学生当前 org_id 解释。
ALTER TABLE practice_participant
    ADD COLUMN student_org_id BIGINT NULL AFTER student_id,
    ADD CONSTRAINT fk_practice_student_org FOREIGN KEY (student_org_id) REFERENCES sys_org(id);
