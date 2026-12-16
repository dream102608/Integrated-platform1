-- 开课班级决定管理范围；学校管理员开放后，学生选课范围按 school_id 判断。
SET NAMES utf8mb4;

CREATE TABLE course (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    class_id BIGINT NOT NULL,
    school_id BIGINT NOT NULL,
    creator_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    hours DECIMAL(6,2) NOT NULL,
    pass_score INT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    reason VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (class_id) REFERENCES sys_org(id),
    FOREIGN KEY (school_id) REFERENCES sys_org(id),
    FOREIGN KEY (creator_id) REFERENCES sys_user(id),
    INDEX idx_course_open (school_id,status),
    CHECK (status IN ('DRAFT','PENDING','REJECTED','PUBLISHED','OPEN')),
    CHECK (hours > 0 AND pass_score BETWEEN 1 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE course_lesson (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    chapter VARCHAR(100) NOT NULL,
    title VARCHAR(100) NOT NULL,
    url VARCHAR(1024) NOT NULL,
    duration INT NOT NULL,
    required BOOLEAN NOT NULL,
    FOREIGN KEY (course_id) REFERENCES course(id),
    CHECK (duration > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE course_question (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    type VARCHAR(12) NOT NULL,
    prompt VARCHAR(1000) NOT NULL,
    choices JSON NOT NULL,
    answer VARCHAR(8) NOT NULL,
    points INT NOT NULL,
    FOREIGN KEY (course_id) REFERENCES course(id),
    CHECK (type IN ('SINGLE','MULTIPLE','BOOLEAN','TEXT')),
    CHECK (points BETWEEN 1 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 一次选课只允许一个活跃课时计时，避免多窗口同时累加。
CREATE TABLE course_enrollment (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    active_lesson BIGINT,
    last_pulse DATETIME(3),
    UNIQUE (course_id,student_id),
    FOREIGN KEY (course_id) REFERENCES course(id),
    FOREIGN KEY (student_id) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE course_progress (
    enrollment_id BIGINT NOT NULL,
    lesson_id BIGINT NOT NULL,
    resume_position INT NOT NULL,
    watched INT NOT NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY(enrollment_id,lesson_id),
    FOREIGN KEY (enrollment_id) REFERENCES course_enrollment(id),
    FOREIGN KEY (lesson_id) REFERENCES course_lesson(id),
    CHECK (watched >= 0 AND resume_position >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE course_attempt (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    enrollment_id BIGINT NOT NULL,
    answers JSON NOT NULL,
    objective_score INT NOT NULL,
    submitted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    manual_score INT,
    published_at DATETIME,
    publisher_id BIGINT,
    FOREIGN KEY (enrollment_id) REFERENCES course_enrollment(id),
    FOREIGN KEY (publisher_id) REFERENCES sys_user(id),
    CHECK (objective_score BETWEEN 0 AND 100),
    CHECK (manual_score >= 0 AND manual_score + objective_score <= 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE course_award (
    enrollment_id BIGINT PRIMARY KEY,
    attempt_id BIGINT NOT NULL UNIQUE,
    hours DECIMAL(6,2) NOT NULL,
    certificate_no VARCHAR(50) NOT NULL UNIQUE,
    issued_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (enrollment_id) REFERENCES course_enrollment(id),
    FOREIGN KEY (attempt_id) REFERENCES course_attempt(id),
    CHECK (hours > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
