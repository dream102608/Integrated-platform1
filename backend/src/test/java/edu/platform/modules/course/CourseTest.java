package edu.platform.modules.course;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import edu.platform.core.auth.CoreIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

class CourseTest extends CoreIntegrationTest {
    private static final String ROOT = "/api/course/courses";
    private static final String INPUT = """
            {"classId":4,"title":"基础统计","description":"统计入门","hours":3,"passScore":80,
             "lessons":[{"chapter":"第一章","title":"均值","url":"https://example.org/sample.mp4",
                         "duration":10,"required":true}],
             "questions":[{"type":"SINGLE","prompt":"1+1","options":["2","3"],"answer":"A","points":20},
                          {"type":"MULTIPLE","prompt":"偶数","options":["2","3","4"],"answer":"AC","points":30},
                          {"type":"BOOLEAN","prompt":"2是偶数","options":["正确","错误"],"answer":"A","points":20},
                          {"type":"TEXT","prompt":"如何求均值","options":[],"answer":"","points":30}]}
            """;
    private static final String YES = "{\"approved\":true}";
    private static final String PAPER = "{\"answers\":[\"A\",\"AC\",\"A\",\"总和除以个数\"]}";

    private ResultActions send(MockHttpSession actor, String path, String body) throws Exception {
        return mvc.perform(post(ROOT + path).session(actor).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String create(MockHttpSession actor) throws Exception {
        send(actor, "", INPUT).andExpect(status().isOk());
        return "/" + jdbc.queryForObject("SELECT id FROM course", Long.class);
    }

    private String latest(String course) {
        return course + "/attempts/" + jdbc.queryForObject("SELECT MAX(id) FROM course_attempt", Long.class) + "/publish";
    }

    private ResultActions dashboard(MockHttpSession actor, int pending) throws Exception {
        return mvc.perform(get("/api/dashboard").session(actor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summaries.course.pending").value(pending));
    }

    @Test
    void schoolOpensThenStudyExamFailRetryAndAwardOnce() throws Exception {
        var teacher = sessionOf("class.teacher");
        var admin = sessionOf("college.admin");
        var student = sessionOf("student.one");
        String c = create(teacher);
        send(teacher, c + "/submit-review", "{}").andExpect(status().isOk());
        dashboard(admin, 1);
        send(admin, c + "/review", YES).andExpect(status().isOk());
        dashboard(admin, 0);
        dashboard(sessionOf("school.admin"), 1);
        send(student, c + "/enroll", "{}").andExpect(status().isNotFound());
        send(admin, c + "/open", "{}").andExpect(status().isForbidden());
        send(sessionOf("school.admin"), c + "/open", "{}").andExpect(status().isOk());
        mvc.perform(get(ROOT).session(student)).andExpect(jsonPath("$.data[0].lessons[0].url").doesNotExist());
        send(student, c + "/enroll", "{}").andExpect(status().isOk());
        dashboard(student, 1);
        send(student, c + "/enroll", "{}").andExpect(status().isConflict());
        send(student, c + "/attempts", PAPER).andExpect(status().isConflict());
        long lesson = jdbc.queryForObject("SELECT id FROM course_lesson", Long.class);
        String pulse = "{\"lessonId\":" + lesson + ",\"position\":10,\"seconds\":10}";
        // 首次直接定位结尾不得增加观看秒数。将服务端上次心跳调早，模拟真实播放间隔而不等待。
        send(student, c + "/progress", pulse).andExpect(jsonPath("$.data.watched").value(0));
        send(student, c + "/progress", "{\"lessonId\":" + lesson + ",\"position\":0,\"seconds\":0}")
                .andExpect(status().isOk());
        // 浏览器自然播放结束时两次 HTTP 请求常相差不足整秒，9.8 秒应当确认 10 秒的播放。
        jdbc.update("UPDATE course_enrollment SET last_pulse=TIMESTAMPADD(MICROSECOND,-9800000,NOW(3))");
        send(student, c + "/progress", pulse).andExpect(jsonPath("$.data.watched").value(10));
        mvc.perform(get(ROOT).session(student)).andExpect(jsonPath("$.data[0].questions[0].answer").doesNotExist())
                .andExpect(jsonPath("$.data[0].questions[0].options[0]").value("2"));
        send(student, c + "/attempts", PAPER).andExpect(status().isOk());
        dashboard(student, 0);
        dashboard(teacher, 1);
        send(student, c + "/attempts", PAPER).andExpect(status().isConflict());
        mvc.perform(get(ROOT).session(student))
                .andExpect(jsonPath("$.data[0].enrollments[0].attempts[0].objectiveScore").doesNotExist());
        mvc.perform(get(ROOT).session(teacher))
                .andExpect(jsonPath("$.data[0].enrollments[0].attempts[0].objectiveScore").value(70));
        send(teacher, latest(c), "{\"manualScore\":31}").andExpect(status().isBadRequest());
        send(teacher, latest(c), "{\"manualScore\":0}").andExpect(status().isOk());
        dashboard(student, 1);
        dashboard(teacher, 0);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM course_award", Integer.class));
        send(student, c + "/attempts", PAPER).andExpect(status().isOk());
        String publish = latest(c);
        send(teacher, publish, "{\"manualScore\":20}").andExpect(status().isOk());
        dashboard(student, 0).andExpect(jsonPath("$.data.summaries.course.validHours").value(3));
        send(teacher, publish, "{\"manualScore\":20}").andExpect(status().isConflict());
        send(student, c + "/attempts", PAPER).andExpect(status().isConflict());
        mvc.perform(get(ROOT).session(sessionOf("student.one")))
                .andExpect(jsonPath("$.data[0].enrollments[0].attempts.length()").value(2))
                .andExpect(jsonPath("$.data[0].enrollments[0].certificateNo").isNotEmpty());
        assertEquals(3, jdbc.queryForObject("SELECT SUM(hours) FROM course_award", Integer.class));

        // 撤回不删除旧发放，档案立即失效。重考及格时应产生新的证书且有效时长只有一份。
        String withdraw = publish.replace("/publish", "/withdraw");
        String reason = "{\"reason\":\"评分复核\"}";
        send(teacher, withdraw, reason).andExpect(status().isForbidden());
        send(admin, withdraw, "{}").andExpect(status().isBadRequest());
        send(admin, withdraw, reason).andExpect(status().isOk());
        dashboard(student, 1)
                .andExpect(jsonPath("$.data.summaries.course.validHours").value(0))
                .andExpect(jsonPath("$.data.summaries.course.certificates").value(0));
        send(admin, withdraw, reason).andExpect(status().isConflict());
        mvc.perform(get(ROOT).session(student))
                .andExpect(jsonPath("$.data[0].enrollments[0].certificateNo").doesNotExist())
                .andExpect(jsonPath("$.data[0].enrollments[0].attempts[0].withdrawReason").value("评分复核"));
        send(student, c + "/attempts", PAPER).andExpect(status().isOk());
        send(teacher, latest(c), "{\"manualScore\":20}").andExpect(status().isOk());
        dashboard(student, 0)
                .andExpect(jsonPath("$.data.summaries.course.validHours").value(3))
                .andExpect(jsonPath("$.data.summaries.course.certificates").value(1));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM course_award", Integer.class));
        assertEquals(3, jdbc.queryForObject("SELECT SUM(hours) FROM course_award WHERE revoked_at IS NULL", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log WHERE action='SCORE_WITHDRAWN'", Integer.class));
    }

    @Test
    void invalidPaperSelfReviewAndCrossSchoolAreRejected() throws Exception {
        var admin = sessionOf("college.admin");
        send(admin, "", INPUT.replace("\"AC\"", "\"AX\"")).andExpect(status().isBadRequest());
        send(admin, "", INPUT.replace("\"points\":30", "\"points\":10")).andExpect(status().isBadRequest());
        send(sessionOf("student.one"), "", INPUT).andExpect(status().isForbidden());
        String c = create(admin);
        send(admin, c + "/submit-review", "{}").andExpect(status().isOk());
        send(admin, c + "/review", YES).andExpect(status().isForbidden());
        var school = sessionOf("school.admin");
        send(school, c + "/review", "{\"approved\":false,\"reason\":\"调整题目\"}").andExpect(status().isOk());
        mvc.perform(put(ROOT + c).session(admin).contentType(MediaType.APPLICATION_JSON).content(INPUT))
                .andExpect(status().isOk());
        send(admin, c + "/submit-review", "{}").andExpect(status().isOk());
        send(school, c + "/review", YES).andExpect(status().isOk());
        send(school, c + "/open", "{}").andExpect(status().isOk());
        jdbc.update("INSERT INTO sys_org(id,parent_id,org_type,org_code,org_name) VALUES(5,1,'SCHOOL','S2','二校')");
        jdbc.update("UPDATE course SET school_id=5");
        var student = sessionOf("student.one");
        mvc.perform(get(ROOT).session(student)).andExpect(jsonPath("$.data.length()").value(0));
        send(student, c + "/enroll", "{}").andExpect(status().isForbidden());
    }
}
