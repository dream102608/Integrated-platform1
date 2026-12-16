package edu.platform.modules.course;

import static edu.platform.core.modules.ModuleAccess.*;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.platform.core.auth.Access;
import edu.platform.core.modules.ModuleAccess;
import edu.platform.core.modules.ModuleEntry;
import edu.platform.modules.course.CourseMapper.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class CourseService implements ModuleEntry {
    record LessonInput(@NotBlank @Size(max=100) String chapter, @NotBlank @Size(max=100) String title,
                       @NotBlank @Size(max=1024) String url, @Min(1) @Max(86400) int duration,
                       boolean required) {}
    record QuestionInput(@NotNull @Pattern(regexp="SINGLE|MULTIPLE|BOOLEAN|TEXT") String type,
                         @NotBlank @Size(max=1000) String prompt,
                         @NotNull @Size(max=8) List<@NotBlank @Size(max=300) String> options,
                         @NotNull @Size(max=8) String answer, @Min(1) @Max(100) int points) {}
    record Input(@Positive long classId, @NotBlank @Size(max=100) String title,
                 @NotBlank @Size(max=2000) String description,
                 @NotNull @Positive @Digits(integer=4,fraction=2) BigDecimal hours,
                 @Min(1) @Max(100) int passScore,
                 @NotEmpty @Size(max=50) List<@Valid @NotNull LessonInput> lessons,
                 @NotEmpty @Size(max=100) List<@Valid @NotNull QuestionInput> questions) {}
    record Pulse(@Positive long lessonId, @Min(0) int position, @Min(0) @Max(30) int seconds) {}
    record Learner(@JsonUnwrapped Enrollment enrollment, List<Progress> progress, List<Attempt> attempts) {}
    record View(@JsonUnwrapped Course course, List<Lesson> lessons, List<Question> questions,
                List<Learner> enrollments) {}

    private final CourseMapper mapper;
    private final ModuleAccess access;
    private final ObjectMapper json;

    CourseService(CourseMapper mapper, ModuleAccess access, ObjectMapper json) {
        this.mapper = mapper;
        this.access = access;
        this.json = json;
    }

    @Override public String id() { return "course"; }
    @Override public boolean visibleTo(Access actor) { return true; }

    @Override
    @Transactional(readOnly = true)
    public Summary summarize(Access actor, List<Long> orgIds) {
        if (student(actor)) {
            return mapper.studentSummary(actor.userId(), actor.orgId());
        }
        boolean canOpen = "PLATFORM_ADMIN".equals(actor.roleCode()) || "SCHOOL_ADMIN".equals(actor.roleCode());
        return Summary.staff(mapper.pendingWork(orgIds, actor.userId(), access.canReview(actor), canOpen));
    }

    @Transactional(readOnly = true)
    List<View> list(Access actor) {
        var scope = access.visible(actor);
        Long self = student(actor) ? actor.userId() : null;
        var courses = mapper.courses(scope, self, actor.userId());
        if (courses.isEmpty()) return List.of();
        var ids = courses.stream().map(Course::id).toList();
        var lessons = mapper.lessons(ids).stream().collect(Collectors.groupingBy(Lesson::courseId));
        var questions = mapper.questions(ids).stream().collect(Collectors.groupingBy(Question::courseId));
        var enrolled = mapper.enrollments(ids, scope, self);
        var keys = enrolled.stream().map(Enrollment::id).toList();
        Map<Long,List<Progress>> progress = keys.isEmpty() ? Map.of() : mapper.progress(keys).stream()
                .collect(Collectors.groupingBy(Progress::enrollmentId));
        Map<Long,List<Attempt>> attempts = keys.isEmpty() ? Map.of() : mapper.attempts(keys, self != null).stream()
                .collect(Collectors.groupingBy(Attempt::enrollmentId));
        var learners = enrolled.stream().map(e -> new Learner(e, progress.getOrDefault(e.id(), List.of()),
                attempts.getOrDefault(e.id(), List.of()))).collect(Collectors.groupingBy(e -> e.enrollment().courseId()));
        return courses.stream().map(c -> view(c, lessons.get(c.id()), questions.get(c.id()),
                learners.getOrDefault(c.id(), List.of()), self != null)).toList();
    }

    private View view(Course c, List<Lesson> lessons, List<Question> paper, List<Learner> learners, boolean student) {
        if (!student) return new View(c, lessons, paper, learners);
        // 先裁剪再序列化，不能将答案或未选课视频 URL 发到浏览器再隐藏。
        if (learners.isEmpty()) {
            var outline = lessons.stream().map(l -> new Lesson(l.id(), l.courseId(), l.chapter(), l.title(),
                    null, l.duration(), l.required())).toList();
            return new View(c, outline, List.of(), learners);
        }
        var exam = complete(lessons, learners.get(0).progress()) ? paper.stream()
                .map(q -> new Question(q.id(), q.courseId(), q.type(), q.prompt(), q.options(), null, q.points()))
                .toList() : List.<Question>of();
        return new View(c, lessons, exam, learners);
    }

    private boolean complete(List<Lesson> lessons, List<Progress> progress) {
        return lessons.stream().filter(Lesson::required).allMatch(l -> progress.stream()
                .anyMatch(p -> p.lessonId() == l.id() && p.watched() >= l.duration()));
    }

    Created save(Access actor, Long id, Input input) {
        long school = access.staff(actor, input.classId());
        validate(input);
        if (id == null) {
            mapper.create(input, school, actor.userId());
            id = mapper.insertedId();
        } else {
            Course c = required(mapper.lock(id));
            allow(c.classId() == input.classId() && c.creatorId() == actor.userId());
            editable(c);
            mapper.edit(id, input);
            mapper.clearLessons(id);
            mapper.clearQuestions(id);
        }
        for (var lesson : input.lessons()) mapper.addLesson(id, lesson);
        for (var q : input.questions()) mapper.addQuestion(id, q, json.valueToTree(q.options()).toString());
        access.audit(actor, "COURSE_SAVED", "COURSE", id);
        return new Created(id);
    }

    private void validate(Input input) {
        if (input.lessons().stream().noneMatch(LessonInput::required)) throw bad("至少设置一个必修课时");
        for (var l : input.lessons()) {
            try {
                URI uri = URI.create(l.url());
                if (uri.getHost() == null || uri.getUserInfo() != null
                        || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
                    throw bad("请使用 HTTP 或 HTTPS 视频地址");
                }
            } catch (IllegalArgumentException invalid) {
                throw bad("课时视频地址格式不正确");
            }
        }
        if (input.questions().stream().mapToInt(QuestionInput::points).sum() != 100) throw bad("试卷总分应为 100 分");
        for (var q : input.questions()) {
            if ("TEXT".equals(q.type())) {
                if (!q.options().isEmpty() || !q.answer().isEmpty()) throw bad("主观题不设选项或标准答案");
            } else {
                int count = q.options().size();
                if (count < 2 || q.options().stream().distinct().count() != count
                        || ("BOOLEAN".equals(q.type()) && !q.options().equals(List.of("正确","错误")))) {
                    throw bad("选择题需至少两个不同选项，判断题选项固定为正确、错误");
                }
                validateChoice(q.type(), count, q.answer());
                if ("MULTIPLE".equals(q.type()) && q.answer().length() < 2) throw bad("多选题至少设置两个正确选项");
            }
        }
    }

    private void validateChoice(String type, int count, String answer) {
        if (answer.isEmpty() || (!"MULTIPLE".equals(type) && answer.length() != 1)) throw bad("请检查答案数量");
        int previous = -1;
        for (char letter : answer.toCharArray()) {
            int index = letter - 'A';
            if (index <= previous || index >= count) throw bad("答案应按选项字母顺序填写，不可重复或超出范围");
            previous = index;
        }
    }

    private void editable(Course c) {
        check("DRAFT".equals(c.status()) || "REJECTED".equals(c.status()), "仅草稿或驳回课程可编辑或提交");
    }

    private Course managed(Access actor, long id) {
        Course c = required(mapper.lock(id));
        access.staff(actor, c.classId());
        // 双身份用户已经选修的课程不能再切换到教师身份查看试题答案或评阅同学。
        allow(mapper.enrollment(id, actor.userId()) == null);
        return c;
    }

    void submit(Access actor, long id) {
        Course c = managed(actor, id);
        allow(actor.userId() == c.creatorId());
        editable(c);
        mapper.transition(id, "PENDING", null);
        access.audit(actor, "COURSE_SUBMITTED", "COURSE", id);
    }

    void review(Access actor, long id, Decision decision) {
        Course c = managed(actor, id);
        access.reviewer(actor, c.creatorId());
        check("PENDING".equals(c.status()), "课程不在待审核状态");
        String status = decision.approved() ? "PUBLISHED" : "REJECTED";
        mapper.transition(id, status, decision.comment());
        access.audit(actor, "COURSE_" + status, "COURSE", id);
    }

    void open(Access actor, long id) {
        Course c = managed(actor, id);
        allow("PLATFORM_ADMIN".equals(actor.roleCode()) ||
                ("SCHOOL_ADMIN".equals(actor.roleCode()) && actor.orgId() == c.schoolId()));
        check("PUBLISHED".equals(c.status()), "只有审核通过且未开放的课程可开放");
        mapper.transition(id, "OPEN", null);
        access.audit(actor, "COURSE_OPENED", "COURSE", id);
    }

    private Course available(Access actor, long id) {
        Course c = required(mapper.lock(id));
        allow(access.inSchool(actor) == c.schoolId() && actor.userId() != c.creatorId());
        return required("OPEN".equals(c.status()) ? c : null);
    }

    void enroll(Access actor, long id) {
        available(actor, id);
        check(mapper.enrollment(id, actor.userId()) == null, "已经选过这门课");
        mapper.enroll(id, actor.userId());
        access.audit(actor, "COURSE_ENROLLED", "COURSE", id);
    }

    Progress progress(Access actor, long id, Pulse pulse) {
        available(actor, id);
        long enrollment = required(mapper.enrollment(id, actor.userId()));
        Lesson lesson = required(mapper.lessons(List.of(id)).stream()
                .filter(l -> l.id() == pulse.lessonId()).findFirst().orElse(null));
        if (pulse.position() > lesson.duration()) throw bad("断点超过课时长度");
        var last = mapper.progress(List.of(enrollment)).stream()
                .filter(p -> p.lessonId() == lesson.id()).findFirst()
                .orElse(new Progress(enrollment, lesson.id(), 0, 0));
        // 首次播放、切换课时和拖动只存断点。之后每次最多计实际经过的秒数和播放位置增量的较小值。
        Long micros = mapper.elapsedMicros(enrollment, lesson.id());
        // 5 秒视频的首尾请求可能只相隔 4.99 秒，向下截断会使自然播放永远差最后一秒。
        // 取最近整数并让数据库结转舍入误差，不能在每次心跳重新获得半秒宽限。
        int elapsed = micros == null ? 0 : (int) Math.min(30, Math.max(0, Math.round(micros / 1_000_000d)));
        int increment = Math.min(Math.min(elapsed, pulse.seconds()), Math.max(0, pulse.position() - last.position()));
        int watched = Math.min(lesson.duration(), last.watched() + increment);
        mapper.saveProgress(enrollment, lesson.id(), pulse.position(), watched);
        mapper.pulse(enrollment, lesson.id(), increment);
        return new Progress(enrollment, lesson.id(), pulse.position(), watched);
    }

    void attempt(Access actor, long id, List<String> answers) {
        Course c = available(actor, id);
        long enrollment = required(mapper.enrollment(id, actor.userId()));
        check(complete(mapper.lessons(List.of(id)), mapper.progress(List.of(enrollment))), "请先完成所有必修课时");
        var previous = mapper.attempts(List.of(enrollment), false);
        if (!previous.isEmpty()) {
            Attempt last = previous.get(0);
            check(last.publishedAt() != null, "已交卷，请等待成绩发布");
            check(last.withdrawnAt() != null || last.objectiveScore() + last.manualScore() < c.passScore(),
                    "课程已通过，不能重复考试");
        }
        var questions = mapper.questions(List.of(id));
        if (questions.size() != answers.size()) throw bad("请完成全部题目");
        int score = 0;
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            if ("TEXT".equals(q.type())) continue;
            try {
                validateChoice(q.type(), json.readTree(q.options()).size(), answers.get(i));
            } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) {
                throw new IllegalStateException("试卷选项数据异常", invalid);
            }
            if (q.answer().equals(answers.get(i))) score += q.points();
        }
        mapper.attempt(enrollment, json.valueToTree(answers).toString(), score);
        access.audit(actor, "EXAM_SUBMITTED", "ATTEMPT", mapper.insertedId());
    }

    void publish(Access actor, long id, long attempt, int manual) {
        Course c = managed(actor, id);
        check("OPEN".equals(c.status()), "课程未开放");
        Mark mark = required(mapper.mark(id, attempt));
        // 本校可跨班选课，但教师只能评阅自己被授权班级的学生。
        allow(mark.studentId() != actor.userId() && access.visible(actor).contains(mark.orgId()));
        int maximum = mapper.questions(List.of(id)).stream().filter(q -> "TEXT".equals(q.type()))
                .mapToInt(Question::points).sum();
        if (manual < 0 || manual > maximum) throw bad("主观题得分须在 0 至 " + maximum + " 分之间");
        check(mark.publishedAt() == null && mapper.publish(attempt, manual, actor.userId()) == 1, "成绩已发布");
        if (manual + mark.objectiveScore() >= c.passScore()) {
            mapper.award(mark.enrollmentId(), attempt, c.hours());
            access.audit(actor, "COURSE_AWARDED", "ENROLLMENT", mark.enrollmentId());
        }
        access.audit(actor, "SCORE_PUBLISHED", "ATTEMPT", attempt);
    }

    void withdraw(Access actor, long id, long attempt, String reason) {
        managed(actor, id);
        Mark mark = required(mapper.mark(id, attempt));
        access.reviewer(actor, mark.studentId());
        allow(access.visible(actor).contains(mark.orgId()));
        check(mapper.latest(mark.enrollmentId()) == attempt, "只能撤回最新一次成绩");
        check(mapper.withdraw(attempt, actor.userId(), reason.strip()) == 1, "成绩尚未发布或已撤回");
        // 未及格没有发放；及格的发放也只标记撤回，保留被作废的证书编号。
        if (mapper.revoke(attempt) == 1) {
            access.audit(actor, "COURSE_REVOKED", "ENROLLMENT", mark.enrollmentId());
        }
        access.audit(actor, "SCORE_WITHDRAWN", "ATTEMPT", attempt);
    }
}
