-- 本地演示账号，不会在应用启动时自动执行。
-- 仅用于执行过 V001、V002 的独立演示库。非空库直接跳过，重跑不还原密码、不追加授权。
-- 账号均为虚构数据。初始密码是 ChangeMe1，首次登录必须修改。
-- 不要把该密码用于正式环境。
SET NAMES utf8mb4;

START TRANSACTION;
SET @empty_demo = NOT EXISTS (SELECT 1 FROM sys_user) AND NOT EXISTS (SELECT 1 FROM sys_org WHERE id <> 1);
INSERT INTO sys_org (id, parent_id, org_type, org_code, org_name)
    SELECT 2, 1, 'SCHOOL', 'S01', '示范学校' WHERE @empty_demo;
INSERT INTO sys_org (id, parent_id, org_type, org_code, org_name)
    SELECT 3, 2, 'COLLEGE', 'C01', '计算机学院' WHERE @empty_demo
    UNION ALL SELECT 5, 2, 'COLLEGE', 'C02', '管理学院' WHERE @empty_demo;
INSERT INTO sys_org (id, parent_id, org_type, org_code, org_name)
    SELECT 4, 3, 'CLASS', 'CL01', '软件1班' WHERE @empty_demo
    UNION ALL SELECT 6, 5, 'CLASS', 'CL02', '管理1班' WHERE @empty_demo;

INSERT INTO sys_user
    (id, username, mobile, real_name, password_hash, school_id, org_id, student_no, school_status)
SELECT id, username, mobile, real_name, '$2a$10$B5RN8oQ1Q/GTtiei0WV/4.oGzh1oZXS6WIGnBG25TmNNYC/D2Wfby',
       school_id, org_id, student_no, IF(student_no IS NULL, NULL, 'IN_SCHOOL')
FROM (
    SELECT 1 id, 'platform.admin' username, '13800001001' mobile, '平台管理员' real_name,
           NULL school_id, 1 org_id, NULL student_no
    UNION ALL SELECT 2, 'school.admin', '13800001002', '学校管理员', 2, 2, NULL
    UNION ALL SELECT 3, 'college.admin', '13800001003', '学院管理员', 2, 3, NULL
    UNION ALL SELECT 4, 'class.teacher', '13800001004', '班级教师', 2, 4, NULL
    UNION ALL SELECT 5, 'student.one', '13800001005', '示范学生', 2, 4, 'S0001'
) demo WHERE @empty_demo;

INSERT INTO sys_user_role (user_id, role_id, scope_org_id)
    SELECT id, id, org_id FROM sys_user WHERE @empty_demo AND id BETWEEN 1 AND 5 ORDER BY id;
-- 双身份仅用于演示切换，默认学生身份，切换后才能查看该班名录。
INSERT INTO sys_user_role (user_id, role_id, scope_org_id) SELECT 5, 4, 4 WHERE @empty_demo;
COMMIT;
