package edu.platform.core.directory;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.platform.core.auth.CoreIntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class RegistrationTest extends CoreIntegrationTest {
    private static final String INVITES = "/api/users/invitations";
    private static final String REGISTER = "/api/auth/register";
    private static final String FORM = """
            {"orgId":4,"realName":"演示新生","studentNo":"00120","mobile":"13800000998"}
            """;
    private static final String CHOSEN = "StudentPass88";
    @Autowired ObjectMapper json;

    private MockHttpServletRequestBuilder send(String path, String body) {
        return post(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String issue(MockHttpSession admin) throws Exception {
        var response = mvc.perform(send(INVITES, FORM).session(admin))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.expiresAt").isNotEmpty()).andReturn().getResponse();
        String code = json.readTree(response.getContentAsByteArray()).at("/data/inviteCode").asText();
        assertTrue(code.matches("[0-9a-f]{32}"));
        return code;
    }

    private String form(String code, String realName) throws Exception {
        return json.writeValueAsString(Map.of("inviteCode", code, "studentNo", "00120",
                "realName", realName, "password", CHOSEN));
    }

    @Test
    void invitationCreatesOnlyOneStudentAndDoesNotLogInAutomatically() throws Exception {
        var admin = sessionOf("college.admin");
        String code = issue(admin);
        assertEquals(8, jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_registration_invite
                WHERE code_hash=SHA2(?,256) AND used_by IS NULL AND expires_at > NOW()
                """, Integer.class, code));
        var result = mvc.perform(send(REGISTER, form(code, "新生甲")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.realName").value("新生甲"))
                .andExpect(jsonPath("$.data.password").doesNotExist()).andReturn();
        assertNull(result.getRequest().getSession(false));
        long user = id("新生甲");
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_registration_invite i
                JOIN sys_user u ON u.id=i.used_by JOIN sys_user_role g ON g.user_id=u.id
                WHERE i.used_at IS NOT NULL AND u.id=? AND u.school_id=2 AND u.student_no='00120'
                AND u.org_id=4 AND u.school_status='IN_SCHOOL' AND u.must_change_password=0
                AND g.scope_org_id=4 AND g.role_id=5
                """, Integer.class, user));
        assertTrue(ENCODER.matches(CHOSEN, jdbc.queryForObject(
                "SELECT password_hash FROM sys_user WHERE id=?", String.class, user)));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log WHERE action IN ('INVITE_ISSUED','STUDENT_REGISTERED')
                """, Integer.class));
        for (String account : List.of("新生甲", "13800000998")) {
            var student = sessionOf(account, CHOSEN);
            mvc.perform(get("/api/auth/session").session(student))
                    .andExpect(jsonPath("$.data.grants", hasSize(1)))
                    .andExpect(jsonPath("$.data.grants[0].roleCode").value("STUDENT"))
                    .andExpect(jsonPath("$.data.mustChangePassword").value(false));
            mvc.perform(get("/api/users/directory").session(student))
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.records[0].studentNo").value("00120"));
            mvc.perform(get("/api/dashboard").session(student))
                    .andExpect(jsonPath("$.data.studentCount").value(1));
        }
        mvc.perform(get("/api/users/directory?keyword=新生甲").session(admin))
                .andExpect(jsonPath("$.data.records[0].realName").value("新生甲"));
        mvc.perform(send(REGISTER, form(code, "second.name"))).andExpect(status().isBadRequest());
        mvc.perform(send(INVITES, FORM).session(admin)).andExpect(status().isConflict());
    }

    @Test
    void inviteRequiresActiveAdminWithClassInScope() throws Exception {
        mvc.perform(send(INVITES, FORM)).andExpect(status().isUnauthorized());
        for (String name : List.of("class.teacher", "student.one", "platform.admin")) {
            mvc.perform(send(INVITES, FORM).session(sessionOf(name))).andExpect(status().isForbidden());
        }
        var admin = sessionOf("college.admin");
        mvc.perform(send(INVITES, FORM.replace("00120", "S0001")).session(admin)).andExpect(status().isConflict());
        mvc.perform(send(INVITES, FORM.replace(":4,", ":3,")).session(admin)).andExpect(status().isBadRequest());
        jdbc.update("INSERT INTO sys_org(id,parent_id,org_type,org_code,org_name) VALUES(5,2,'COLLEGE','C2','二院')");
        String code = issue(admin);
        jdbc.update("UPDATE sys_org SET parent_id=5 WHERE id=4");
        mvc.perform(send(INVITES, FORM).session(admin)).andExpect(status().isForbidden());
        mvc.perform(send(REGISTER, form(code, "other.class"))).andExpect(status().isBadRequest());
        assertEquals(8, jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class));
    }

    @Test
    void replacedExpiredAndRevokedInvitesCannotBeUsed() throws Exception {
        var admin = sessionOf("school.admin");
        String original = issue(admin);
        String replacement = issue(admin);
        assertNotEquals(original, replacement);
        mvc.perform(send(REGISTER, form(original, "old.invite"))).andExpect(status().isBadRequest());
        jdbc.update("UPDATE sys_registration_invite SET expires_at=NOW() - INTERVAL 1 SECOND");
        mvc.perform(send(REGISTER, form(replacement, "expired.invite"))).andExpect(status().isBadRequest());
        String latest = issue(admin);
        jdbc.update("UPDATE sys_user SET user_status='DISABLED' WHERE username='school.admin'");
        mvc.perform(send(REGISTER, form(latest, "disabled.invite"))).andExpect(status().isBadRequest());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_registration_invite WHERE used_by IS NOT NULL",
                Integer.class));
    }

    @Test
    void invalidInputAndDuplicateUsernameDoNotConsumeTheInvite() throws Exception {
        var admin = changedAdmin();
        String code = issue(admin);
        String valid = form(code, "student.retry");
        mvc.perform(send(REGISTER, valid).session(admin)).andExpect(status().isConflict());
        for (String body : List.of("{}", valid.replace("00120", "120"), valid.replace(CHOSEN, "short"),
                valid.replace("student.retry", ""), valid.replace("student.retry", "名".repeat(51)),
                valid.replace("student.retry", "13800000001"),
                valid.replace("{", "{\"roleCode\":\"TEACHER\",\"orgId\":1,"))) {
            mvc.perform(send(REGISTER, body)).andExpect(status().isBadRequest());
        }
        mvc.perform(send(REGISTER, form(code, "student.one"))).andExpect(status().isConflict());
        mvc.perform(send(REGISTER, valid)).andExpect(status().isOk());
    }

    @Test
    void concurrentRegistrationsConsumeTheInvitationOnce() throws Exception {
        String code = issue(sessionOf("school.admin"));
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> register = () -> mvc.perform(send(REGISTER, form(code, "concurrent.student")))
                    .andReturn().getResponse().getStatus();
            var first = pool.submit(register);
            var second = pool.submit(register);
            assertEquals(List.of(200, 400), List.of(first.get(10, TimeUnit.SECONDS),
                    second.get(10, TimeUnit.SECONDS)).stream().sorted().toList());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log WHERE action='STUDENT_REGISTERED'
                """, Integer.class));
    }

    @Test
    void guestProbeIsAnonymousAndExpiredSessionsDoNotGrantAccess() throws Exception {
        var guest = mvc.perform(get("/api/auth/session")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(nullValue())).andReturn();
        assertNull(guest.getRequest().getSession(false));
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        var session = sessionOf("platform.admin");
        mvc.perform(get("/api/auth/session").session(session))
                .andExpect(jsonPath("$.data.mustChangePassword").value(true));
        jdbc.update("UPDATE sys_user SET auth_version=auth_version+1 WHERE username='platform.admin'");
        mvc.perform(get("/api/auth/session").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(nullValue()));
        assertTrue(session.isInvalid());
        mvc.perform(login("student.one", "密".repeat(25))).andExpect(status().isBadRequest());
    }
}
