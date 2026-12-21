package edu.platform.modules.course;

import static edu.platform.core.modules.ModuleAccess.*;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.platform.core.auth.Access;
import edu.platform.core.file.FileInfo;
import edu.platform.core.file.UserFileService;
import edu.platform.core.modules.ModuleAccess;
import edu.platform.core.modules.ModuleEntry;
import edu.platform.core.notification.NotificationService;
import edu.platform.modules.course.CourseMapper.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
class CourseService implements ModuleEntry {
    record LessonInput(@NotBlank @Size(max=100) String chapter, @NotBlank @Size(max=100) String title,
                       @NotBlank @Size(max=1024) String url, @Size(max=1024) String materialUrl,
                       @Min(1) @Max(86400) int duration,
                       boolean required) {}
    record QuestionInput(@NotNull @Pattern(regexp="SINGLE|MULTIPLE|BOOLEAN|TEXT") String type,
                         @NotBlank @Size(max=1000) String prompt,
                         @NotNull @Size(max=8) List<@NotBlank @Size(max=300) String> options,
                         @NotNull @Size(max=8) String answer, @Min(1) @Max(100) int points) {}
    record Input(@Positive long classId, @NotBlank @Size(max=100) String title,
                 @NotBlank @Size(max=2000) String description,
                 @Size(max=1024) String coverUrl, @Size(max=50) String category,
                 @Size(max=100) String teacherName, @Size(max=100) String institution,
                 @Size(max=100) String leaderName, @Size(max=1000) String rules,
                 Boolean recommended,
                 @NotNull @Positive @Digits(integer=4,fraction=2) BigDecimal hours,
                 @Min(1) @Max(100) int passScore,
                 @NotEmpty @Size(max=50) List<@Valid @NotNull LessonInput> lessons,
                 @NotEmpty @Size(max=100) List<@Valid @NotNull QuestionInput> questions) {}
    record Pulse(@Positive long lessonId, @Min(0) int position, @Min(0) @Max(30) int seconds) {}
    record Learner(@JsonUnwrapped Enrollment enrollment, List<Progress> progress, List<Attempt> attempts) {}
    record MaterialView(long id, String originalName, long fileSize, LocalDateTime createdAt) {}
    record View(@JsonUnwrapped Course course, List<Lesson> lessons, List<Question> questions,
                List<MaterialView> materials, List<Learner> enrollments, List<SchoolRef> schools) {}
    record Item(@Positive long questionId, @Min(0) int score) {}
    record Grading(@NotNull @Size(max=100) List<@Valid @NotNull Item> items, @Size(max=500) String reason) {}
    record VideoCheck(boolean reachable, int status, String contentType, String message) {}
    record SchoolOpened(boolean opened, List<SchoolRef> schools) {}

    private final CourseMapper mapper;
    private final ModuleAccess access;
    private final ObjectMapper json;
    private final UserFileService files;
    private final NotificationService notifications;

    CourseService(CourseMapper mapper, ModuleAccess access, ObjectMapper json, UserFileService files,
                  NotificationService notifications) {
        this.mapper = mapper;
        this.access = access;
        this.json = json;
        this.files = files;
        this.notifications = notifications;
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
        var materials = mapper.materials(ids).stream().collect(Collectors.groupingBy(CourseMapper.Material::courseId));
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
                materials.getOrDefault(c.id(), List.of()), learners.getOrDefault(c.id(), List.of()), self != null,
                mapper.openedSchools(c.id()))).toList();
    }

    private View view(Course c, List<Lesson> lessons, List<Question> paper, List<CourseMapper.Material> materials,
                      List<Learner> learners, boolean student, List<SchoolRef> schools) {
        List<MaterialView> visibleMaterials = materials.stream()
                .map(f -> new MaterialView(f.id(), f.originalName(), f.fileSize(), f.createdAt())).toList();
        if (!student) return new View(c, lessons, paper, visibleMaterials, learners, schools);
        // 先裁剪再序列化，不能将答案或未选课视频 URL 发到浏览器再隐藏。
        if (learners.isEmpty()) {
            var outline = lessons.stream().map(l -> new Lesson(l.id(), l.courseId(), l.chapter(), l.title(),
                    null, null, l.duration(), l.required())).toList();
            return new View(c, outline, List.of(), List.of(), learners, schools);
        }
        var exam = complete(lessons, learners.get(0).progress()) ? paper.stream()
                .map(q -> new Question(q.id(), q.courseId(), q.type(), q.prompt(), q.options(), null, q.points()))
                .toList() : List.<Question>of();
        return new View(c, lessons, exam, visibleMaterials, learners, schools);
    }

    private boolean complete(List<Lesson> lessons, List<Progress> progress) {
        return lessons.stream().filter(Lesson::required).allMatch(l -> progress.stream()
                .anyMatch(p -> p.lessonId() == l.id() && p.watched() >= l.duration()));
    }

    Created save(Access actor, Long id, Input input) {
        input = normalize(input);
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
        access.audit(actor, "COURSE_SAVED", "COURSE", id, input.classId());
        return new Created(id);
    }

    private Input normalize(Input in) {
        return new Input(in.classId(), in.title(), in.description(), trimToNull(in.coverUrl()),
                trimToNull(in.category()), trimToNull(in.teacherName()), trimToNull(in.institution()),
                trimToNull(in.leaderName()), trimToNull(in.rules()), Boolean.TRUE.equals(in.recommended()),
                in.hours(), in.passScore(), in.lessons(), in.questions());
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) return null;
        return value.strip();
    }

    List<FileInfo> uploadMaterials(Access actor, long id, List<MultipartFile> uploads) {
        Course c = managed(actor, id);
        allow(c.creatorId() == actor.userId());
        editable(c);
        List<MultipartFile> filesToUpload = uploads == null ? List.of() : uploads;
        if (filesToUpload.isEmpty() || filesToUpload.size() > 5) throw bad("请选择 1 至 5 个课程资料文件");
        if (filesToUpload.stream().filter(Objects::nonNull).mapToLong(MultipartFile::getSize).sum()
                > 25L * 1024 * 1024) throw bad("课程资料总大小不能超过 25 MB");
        List<FileInfo> result = filesToUpload.stream()
                .map(file -> files.uploadForBusiness(actor, "COURSE_MATERIAL", id, file)).toList();
        access.audit(actor, "COURSE_MATERIALS_UPLOADED", "COURSE", id, c.classId());
        return result;
    }

    private void validate(Input input) {
        if (input.coverUrl() != null) validateWebUrl(input.coverUrl(), "封面图片");
        if (input.lessons().stream().noneMatch(LessonInput::required)) throw bad("至少设置一个必修课时");
        for (var l : input.lessons()) {
            validateWebUrl(l.url(), "视频");
            if (l.materialUrl() != null && !l.materialUrl().isBlank()) validateWebUrl(l.materialUrl(), "资料");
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

    private void validateWebUrl(String value, String label) {
        try {
            URI uri = URI.create(value);
            if (uri.getHost() == null || uri.getUserInfo() != null
                    || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
                throw bad("请使用 HTTP 或 HTTPS " + label + "地址");
            }
        } catch (IllegalArgumentException invalid) {
            throw bad(label + "地址格式不正确");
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
        access.audit(actor, "COURSE_SUBMITTED", "COURSE", id, c.classId());
    }

    void review(Access actor, long id, Decision decision) {
        Course c = managed(actor, id);
        access.reviewer(actor, c.creatorId());
        check("PENDING".equals(c.status()), "课程不在待审核状态");
        String status = decision.approved() ? "PUBLISHED" : "REJECTED";
        mapper.transition(id, status, decision.comment());
        access.audit(actor, "COURSE_" + status, "COURSE", id, c.classId());
        String outcome = decision.approved() ? "课程审核通过" : "课程需要修改";
        String detail = decision.approved() ? "" : "，原因：" + decision.comment();
        notifications.send(c.creatorId(), "COURSE", outcome, c.title() + detail, "COURSE", id);
    }

    void open(Access actor, long id) {
        Course c = managed(actor, id);
        allow("PLATFORM_ADMIN".equals(actor.roleCode()) ||
                ("SCHOOL_ADMIN".equals(actor.roleCode()) && actor.orgId() == c.schoolId()));
        check("PUBLISHED".equals(c.status()), "只有审核通过且未开放的课程可开放");
        mapper.transition(id, "OPEN", null);
        // 原开课学校自动进入开放列表，后续可由平台管理员增加其他学校。
        mapper.addSchool(id, c.schoolId(), actor.userId());
        access.audit(actor, "COURSE_OPENED", "COURSE", id, c.classId());
        notifications.send(c.creatorId(), "COURSE", "课程已开放",
                c.title() + " 已开放给本校学生选课。", "COURSE", id);
    }

    List<SchoolRef> schools() {
        return mapper.activeSchools();
    }

    SchoolOpened updateSchools(Access actor, long id, List<Long> schoolIds) {
        Course c = required(mapper.lock(id));
        allow("PLATFORM_ADMIN".equals(actor.roleCode()));
        check("OPEN".equals(c.status()), "课程开放后才能调整开放学校");
        var valid = mapper.activeSchools().stream().map(SchoolRef::id).collect(Collectors.toSet());
        var target = schoolIds == null ? java.util.Set.<Long>of()
                : schoolIds.stream().filter(Objects::nonNull).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
        if (!valid.containsAll(target)) throw bad("包含不存在或已停用的学校");
        target.add(c.schoolId());
        var current = mapper.openedSchools(id).stream().map(SchoolRef::id).collect(Collectors.toSet());
        for (Long schoolId : target) if (!current.contains(schoolId)) mapper.addSchool(id, schoolId, actor.userId());
        for (Long schoolId : current) if (!target.contains(schoolId) && schoolId != c.schoolId()) {
            mapper.removeSchool(id, schoolId);
        }
        access.audit(actor, "COURSE_SCHOOLS_UPDATED", "COURSE", id, c.classId());
        return new SchoolOpened(true, mapper.openedSchools(id));
    }

    Created newVersion(Access actor, long id) {
        Course c = required(mapper.lock(id));
        allow(c.creatorId() == actor.userId());
        check("PUBLISHED".equals(c.status()) || "OPEN".equals(c.status()), "仅已发布或已开放的课程可创建新版本");
        mapper.copyCourse(id);
        long newId = mapper.insertedId();
        mapper.copyLessons(id, newId);
        mapper.copyQuestions(id, newId);
        access.audit(actor, "COURSE_VERSION_CREATED", "COURSE", newId, c.classId());
        return new Created(newId);
    }

    VideoCheck checkVideo(Access actor, String url) {
        if (!List.of("PLATFORM_ADMIN", "SCHOOL_ADMIN", "COLLEGE_ADMIN", "TEACHER").contains(actor.roleCode())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "当前身份不能检查视频地址");
        }
        validateWebUrl(url, "视频");
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpResponse<Void> response = client.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(6)).method("HEAD", HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 400) {
                // 部分视频服务器不支持 HEAD，退回到只取 1 字节的 GET 请求检查可播放性。
                response = client.send(HttpRequest.newBuilder(URI.create(url))
                                .timeout(Duration.ofSeconds(6)).header("Range", "bytes=0-0")
                                .method("GET", HttpRequest.BodyPublishers.noBody()).build(),
                        HttpResponse.BodyHandlers.discarding());
            }
            int code = response.statusCode();
            String type = response.headers().firstValue("content-type").orElse("");
            boolean reachable = code >= 200 && code < 400;
            return new VideoCheck(reachable, code, type, reachable ? "视频地址可访问" : "视频地址返回 HTTP " + code);
        } catch (Exception unreachable) {
            if (unreachable instanceof InterruptedException) Thread.currentThread().interrupt();
            return new VideoCheck(false, 0, "", "无法连接视频地址，请检查地址或网络");
        }
    }

    private Course available(Access actor, long id) {
        Course c = required(mapper.lock(id));
        long school = access.inSchool(actor);
        allow(actor.userId() != c.creatorId());
        // 多学校分别开放：原开课学校或 course_school 中已登记的学校学生可选课。
        allow(school == c.schoolId() || mapper.schoolOpened(id, school) > 0);
        return required("OPEN".equals(c.status()) ? c : null);
    }

    void enroll(Access actor, long id) {
        Course c = available(actor, id);
        check(mapper.enrollment(id, actor.userId()) == null, "已经选过这门课");
        mapper.enroll(id, actor.userId());
        access.audit(actor, "COURSE_ENROLLED", "COURSE", id, c.classId());
        notifications.send(c.creatorId(), "COURSE", "有学生选修课程",
                c.title() + "：" + actor.identity().realName() + " 已选课。", "COURSE", id);
    }

    Progress progress(Access actor, long id, Pulse pulse) {
        Course c = available(actor, id);
        long enrollment = required(mapper.enrollment(id, actor.userId()));
        List<Lesson> lessons = mapper.lessons(List.of(id));
        Lesson lesson = required(lessons.stream()
                .filter(l -> l.id() == pulse.lessonId()).findFirst().orElse(null));
        if (pulse.position() > lesson.duration()) throw bad("断点超过课时长度");
        List<Progress> before = mapper.progress(List.of(enrollment));
        boolean wasComplete = complete(lessons, before);
        var last = before.stream()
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
        List<Progress> after = before.stream().filter(p -> p.lessonId() != lesson.id())
                .collect(Collectors.toCollection(java.util.ArrayList::new));
        after.add(new Progress(enrollment, lesson.id(), pulse.position(), watched));
        if (!wasComplete && complete(lessons, after)) {
            notifications.send(actor.userId(), "COURSE", "已满足考试条件",
                    c.title() + "：已完成全部必修课时，可以参加结课考试。", "COURSE", id);
        }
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
        notifications.send(c.creatorId(), "COURSE", "有答卷待评阅",
                c.title() + "：" + actor.identity().realName() + " 已提交答卷，请及时评阅发布成绩。", "COURSE", id);
    }

    private Map<Long, Question> subjectiveQuestions(long courseId) {
        Map<Long, Question> result = new LinkedHashMap<>();
        for (Question q : mapper.questions(List.of(courseId))) {
            if ("TEXT".equals(q.type())) result.put(q.id(), q);
        }
        return result;
    }

    /** 评分先保存为草稿，不改 published_at，也不发放时长或证书。 */
    void saveGrading(Access actor, long id, long attempt, Grading grading) {
        Course c = managed(actor, id);
        check("OPEN".equals(c.status()), "课程未开放");
        Mark mark = required(mapper.mark(id, attempt));
        allow(mark.studentId() != actor.userId() && access.visible(actor).contains(mark.orgId()));
        check(mark.publishedAt() == null, "成绩已发布，不能再保存评分");
        Map<Long, Question> subjective = subjectiveQuestions(id);
        Map<Long, Integer> given = new LinkedHashMap<>();
        for (Item item : grading.items()) {
            if (given.put(item.questionId(), item.score()) != null) throw bad("同一道题不能重复评分");
            Question question = subjective.get(item.questionId());
            if (question == null) throw bad("题目不属于本课程主观题");
            if (item.score() < 0 || item.score() > question.points()) {
                throw bad("题目得分须在 0 至 " + question.points() + " 分之间");
            }
        }
        if (given.size() != subjective.size()) throw bad("请为主观题逐题评分");
        int total = given.values().stream().mapToInt(Integer::intValue).sum();
        for (var entry : given.entrySet()) mapper.saveItem(attempt, entry.getKey(), entry.getValue(), actor.userId());
        mapper.saveGrading(attempt, total, actor.userId());
        String reason = grading.reason() == null || grading.reason().isBlank() ? null : grading.reason().strip();
        mapper.scoreChange(attempt, actor.userId(), mark.manualScore(), total,
                reason != null ? reason : (mark.savedAt() == null ? "保存评分" : "修改评分"));
        access.audit(actor, "SCORE_SAVED", "ATTEMPT", attempt, mark.orgId());
    }

    @Transactional(readOnly = true)
    List<GradedItem> gradingItems(Access actor, long id, long attempt) {
        managed(actor, id);
        Mark mark = required(mapper.mark(id, attempt));
        allow(mark.studentId() != actor.userId() && access.visible(actor).contains(mark.orgId()));
        return mapper.items(attempt);
    }

    @Transactional(readOnly = true)
    List<ScoreChange> scoreChanges(Access actor, long id, long attempt) {
        managed(actor, id);
        Mark mark = required(mapper.mark(id, attempt));
        allow(mark.studentId() != actor.userId() && access.visible(actor).contains(mark.orgId()));
        return mapper.scoreChanges(attempt);
    }

    void publish(Access actor, long id, long attempt, Integer manual) {
        Course c = managed(actor, id);
        check("OPEN".equals(c.status()), "课程未开放");
        Mark mark = required(mapper.mark(id, attempt));
        // 本校可跨班选课，但教师只能评阅自己被授权班级的学生。
        allow(mark.studentId() != actor.userId() && access.visible(actor).contains(mark.orgId()));
        int maximum = mapper.questions(List.of(id)).stream().filter(q -> "TEXT".equals(q.type()))
                .mapToInt(Question::points).sum();
        int score = manual != null ? manual : (mark.manualScore() == null ? 0 : mark.manualScore());
        if (manual == null && maximum > 0 && mark.savedAt() == null) throw bad("请先逐题保存评分或填写主观题得分");
        if (score < 0 || score > maximum) throw bad("主观题得分须在 0 至 " + maximum + " 分之间");
        check(mark.publishedAt() == null && mapper.publish(attempt, score, actor.userId()) == 1, "成绩已发布");
        if (!Objects.equals(mark.manualScore(), score)) {
            mapper.scoreChange(attempt, actor.userId(), mark.manualScore(), score, "发布成绩");
        }
        if (score + mark.objectiveScore() >= c.passScore()) {
            mapper.award(mark.enrollmentId(), attempt, c.hours());
            access.audit(actor, "COURSE_AWARDED", "ENROLLMENT", mark.enrollmentId(), mark.orgId());
        }
        access.audit(actor, "SCORE_PUBLISHED", "ATTEMPT", attempt, mark.orgId());
        int total = score + mark.objectiveScore();
        String result = total >= c.passScore() ? "考试通过" : "考试未通过，可重考";
        notifications.send(mark.studentId(), "COURSE", "课程成绩已发布",
                c.title() + "：" + total + " 分，" + result + "。", "COURSE", id);
        if (total >= c.passScore()) {
            notifications.send(mark.studentId(), "COURSE", "证书已生成",
                    c.title() + "：已生成结课证书 KC-A-" + attempt + "，可在「我的证书」查看。", "COURSE", id);
        }
    }

    void withdraw(Access actor, long id, long attempt, String reason) {
        Course c = managed(actor, id);
        Mark mark = required(mapper.mark(id, attempt));
        access.reviewer(actor, mark.studentId());
        allow(access.visible(actor).contains(mark.orgId()));
        check(mapper.latest(mark.enrollmentId()) == attempt, "只能撤回最新一次成绩");
        check(mapper.withdraw(attempt, actor.userId(), reason.strip()) == 1, "成绩尚未发布或已撤回");
        // 未及格没有发放；及格的发放也只标记撤回，保留被作废的证书编号。
        if (mapper.revoke(attempt) == 1) {
            access.audit(actor, "COURSE_REVOKED", "ENROLLMENT", mark.enrollmentId(), mark.orgId());
        }
        access.audit(actor, "SCORE_WITHDRAWN", "ATTEMPT", attempt, mark.orgId());
        notifications.send(mark.studentId(), "COURSE", "课程成绩已撤回",
                c.title() + "：管理员撤回了最新成绩，原因：" + reason.strip(), "COURSE", id);
    }
}