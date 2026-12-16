package edu.platform.modules.practice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import edu.platform.core.auth.CoreIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

class PracticeTest extends CoreIntegrationTest {
    private static final String ROOT = "/api/practice/projects";
    private static final String INPUT = """
            {"classId":4,"title":"图书整理","description":"整理社区图书","hours":2.5,
             "startsAt":"2020-01-01T00:00:00","endsAt":"2099-01-01T00:00:00"}
            """;
    private static final String YES = "{\"approved\":true}";
    private static final String NO = "{\"approved\":false,\"reason\":\"补充记录\"}";

    private ResultActions send(MockHttpSession actor, String path, String body) throws Exception {
        return mvc.perform(post(ROOT + path).session(actor).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String create(MockHttpSession actor) throws Exception {
        send(actor, "", INPUT).andExpect(status().isOk());
        return "/" + jdbc.queryForObject("SELECT id FROM practice_project", Long.class);
    }

    private ResultActions dashboard(MockHttpSession actor, int pending) throws Exception {
        return mvc.perform(get("/api/dashboard").session(actor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summaries.practice.pending").value(pending));
    }

    @Test
    void reviewResubmitAwardAndArchive() throws Exception {
        var teacher = sessionOf("class.teacher");
        var admin = sessionOf("college.admin");
        var student = sessionOf("student.one");
        String p = create(teacher);
        send(student, p + "/signup", "{}").andExpect(status().isNotFound());
        mvc.perform(get(ROOT).session(student)).andExpect(jsonPath("$.data.length()").value(0));
        send(teacher, p + "/submit-review", "{}").andExpect(status().isOk());
        dashboard(admin, 1);
        dashboard(teacher, 0);
        send(admin, p + "/review", NO).andExpect(status().isOk());
        dashboard(admin, 0);
        mvc.perform(put(ROOT + p).session(teacher).contentType(MediaType.APPLICATION_JSON).content(INPUT))
                .andExpect(status().isOk());
        send(teacher, p + "/submit-review", "{}").andExpect(status().isOk());
        send(admin, p + "/review", YES).andExpect(status().isOk());
        send(student, p + "/signup", "{}").andExpect(status().isOk());
        dashboard(student, 1);
        send(student, p + "/signup", "{}").andExpect(status().isConflict());
        String content = "{\"content\":\"已完成图书整理\"}";
        send(student, p + "/submissions", content).andExpect(status().isConflict());
        send(student, p + "/checkin", "{}").andExpect(status().isOk());
        send(student, p + "/submissions", content).andExpect(status().isOk());
        dashboard(teacher, 1);
        dashboard(student, 0);
        send(teacher, p + "/archive", "{}").andExpect(status().isConflict());
        String review = p + "/participants/" + id("student.one") + "/review";
        send(teacher, review, NO).andExpect(status().isOk());
        dashboard(student, 1);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM practice_award", Integer.class));
        send(student, p + "/submissions", content).andExpect(status().isOk());
        send(teacher, review, YES).andExpect(status().isOk());
        send(teacher, review, YES).andExpect(status().isConflict());
        send(teacher, p + "/archive", "{}").andExpect(status().isOk());
        dashboard(student, 0)
                .andExpect(jsonPath("$.data.summaries.practice.validHours").value(2.5))
                .andExpect(jsonPath("$.data.summaries.practice.certificates").value(1));
        mvc.perform(put(ROOT + p).session(teacher).contentType(MediaType.APPLICATION_JSON).content(INPUT))
                .andExpect(status().isConflict());
        mvc.perform(get(ROOT).session(sessionOf("student.one")))
                .andExpect(jsonPath("$.data[0].status").value("ARCHIVED"))
                .andExpect(jsonPath("$.data[0].participants[0].awardedHours").value(2.5))
                .andExpect(jsonPath("$.data[0].participants[0].certificateNo").isNotEmpty());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM practice_submission", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM practice_award", Integer.class));
    }

    @Test
    void rejectsSelfReviewInvalidInputAndOtherCollege() throws Exception {
        var admin = sessionOf("college.admin");
        send(sessionOf("student.one"), "", INPUT).andExpect(status().isForbidden());
        send(admin, "", "{}").andExpect(status().isBadRequest());
        String p = create(admin);
        send(admin, p + "/submit-review", "{}").andExpect(status().isOk());
        dashboard(admin, 0);
        send(admin, p + "/review", YES).andExpect(status().isForbidden());
        send(sessionOf("school.admin"), p + "/review", "{\"approved\":false}").andExpect(status().isBadRequest());
        jdbc.update("INSERT INTO sys_org(id,parent_id,org_type,org_code,org_name) VALUES(5,2,'COLLEGE','C2','二院')");
        jdbc.update("UPDATE sys_org SET parent_id=5 WHERE id=4");
        mvc.perform(get(ROOT).session(admin)).andExpect(jsonPath("$.data.length()").value(0));
        dashboard(admin, 0);
        send(admin, p + "/submit-review", "{}").andExpect(status().isForbidden());
    }
}
