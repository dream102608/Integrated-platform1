-- 在线课程第三批增强：课程信息、多学校分别开放、题库扩展属性、成绩先保存后发布及修改记录。
SET NAMES utf8mb4;

ALTER TABLE course
    ADD COLUMN cover_url VARCHAR(1024) NULL AFTER description,
    ADD COLUMN category VARCHAR(50) NULL AFTER cover_url,
    ADD COLUMN teacher_name VARCHAR(100) NULL AFTER category,
    ADD COLUMN institution VARCHAR(100) NULL AFTER teacher_name,
    ADD COLUMN leader_name VARCHAR(100) NULL AFTER institution,
    ADD COLUMN rules VARCHAR(1000) NULL AFTER leader_name,
    ADD COLUMN recommended BOOLEAN NOT NULL DEFAULT FALSE AFTER rules,
    ADD COLUMN version INT NOT NULL DEFAULT 1 AFTER recommended;

-- 课程可在多个学校分别开放；原开课学校在首次开放时写入，平台管理员可再增加其他学校。
CREATE TABLE course_school (
    course_id BIGINT NOT NULL,
    school_id BIGINT NOT NULL,
    opened_by BIGINT NOT NULL,
    opened_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (course_id, school_id),
    FOREIGN KEY (course_id) REFERENCES course(id),
    FOREIGN KEY (school_id) REFERENCES sys_org(id),
    FOREIGN KEY (opened_by) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO course_school(course_id, school_id, opened_by, opened_at)
SELECT id, school_id, creator_id, updated_at FROM course WHERE status = 'OPEN';

ALTER TABLE course_question_bank
    ADD COLUMN explanation VARCHAR(1000) NULL AFTER answer,
    ADD COLUMN difficulty VARCHAR(10) NOT NULL DEFAULT 'MEDIUM' AFTER explanation,
    ADD COLUMN tags VARCHAR(200) NULL AFTER difficulty,
    ADD COLUMN knowledge VARCHAR(200) NULL AFTER tags;

-- 评分先保存、后发布：saved_at 记录评分草稿时间，published_at 仍表示正式发布。
ALTER TABLE course_attempt
    ADD COLUMN saved_at DATETIME NULL AFTER published_at,
    ADD COLUMN saved_by BIGINT NULL AFTER saved_at,
    ADD CONSTRAINT fk_course_attempt_saved_by FOREIGN KEY (saved_by) REFERENCES sys_user(id);

-- 主观题逐题评分明细。
CREATE TABLE course_attempt_item (
    attempt_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    score INT NOT NULL,
    grader_id BIGINT NOT NULL,
    graded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (attempt_id, question_id),
    FOREIGN KEY (attempt_id) REFERENCES course_attempt(id),
    FOREIGN KEY (question_id) REFERENCES course_question(id),
    FOREIGN KEY (grader_id) REFERENCES sys_user(id),
    CHECK (score >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 评分保存与发布时的修改记录。
CREATE TABLE course_score_change (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    attempt_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    before_score INT NULL,
    after_score INT NOT NULL,
    reason VARCHAR(500) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (attempt_id) REFERENCES course_attempt(id),
    FOREIGN KEY (actor_id) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;