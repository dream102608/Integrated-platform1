-- 本地演示账号，不会在应用启动时自动执行。
-- 仅用于执行过 V001 且尚无业务用户的空库；重复执行会因唯一约束失败。
-- 账号均为虚构数据。初始密码是 ChangeMe1，首次登录必须修改。
-- 不要把该密码用于正式环境。

INSERT INTO sys_org (id, parent_id, org_type, org_code, org_name) VALUES
    (2, 1, 'SCHOOL', 'S01', '示范学校'),
    (3, 2, 'COLLEGE', 'C01', '计算机学院'),
    (4, 3, 'CLASS', 'CL01', '软件1班');

INSERT INTO sys_user
    (id, username, mobile, real_name, password_hash, user_status, must_change_password, school_id, org_id, student_no)
VALUES
    (1, 'platform.admin', '13800001001', '平台管理员', '$2a$10$B5RN8oQ1Q/GTtiei0WV/4.oGzh1oZXS6WIGnBG25TmNNYC/D2Wfby', 'ACTIVE', TRUE, NULL, 1, NULL),
    (2, 'school.admin', '13800001002', '学校管理员', '$2a$10$B5RN8oQ1Q/GTtiei0WV/4.oGzh1oZXS6WIGnBG25TmNNYC/D2Wfby', 'ACTIVE', TRUE, 2, 2, NULL),
    (3, 'college.admin', '13800001003', '学院管理员', '$2a$10$B5RN8oQ1Q/GTtiei0WV/4.oGzh1oZXS6WIGnBG25TmNNYC/D2Wfby', 'ACTIVE', TRUE, 2, 3, NULL),
    (4, 'class.teacher', '13800001004', '班级教师', '$2a$10$B5RN8oQ1Q/GTtiei0WV/4.oGzh1oZXS6WIGnBG25TmNNYC/D2Wfby', 'ACTIVE', TRUE, 2, 4, NULL),
    (5, 'student.one', '13800001005', '示范学生', '$2a$10$B5RN8oQ1Q/GTtiei0WV/4.oGzh1oZXS6WIGnBG25TmNNYC/D2Wfby', 'ACTIVE', TRUE, 2, 4, 'S0001');

INSERT INTO sys_user_role (user_id, role_id, scope_org_id) VALUES
    (1, 1, 1),
    (2, 2, 2),
    (3, 3, 3),
    (4, 4, 4),
    (5, 5, 4),
    (5, 4, 4);
