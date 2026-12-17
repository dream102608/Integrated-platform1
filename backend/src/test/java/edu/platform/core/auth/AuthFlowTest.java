package edu.platform.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

class AuthFlowTest extends CoreIntegrationTest {

    @Test
    void healthReadsDatabase() throws Exception {
        mvc.perform(get("/api/system/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.backend").value("UP"))
                .andExpect(jsonPath("$.data.database").value("UP"));
    }

    @Test
    void rejectsUnknownPasswordAndBlankInput() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"account\":\"platform.admin\",\"password\":\"wrong-pass\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号或密码错误"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"account\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/login").contentType(MediaType.TEXT_PLAIN).content("account"))
                .andExpect(status().isUnsupportedMediaType());
        assertEquals(0, count("SELECT COUNT(*) FROM sys_audit_log"));
    }

    @Test
    void loginRequiresActiveAccountAndValidGrant() throws Exception {
        mvc.perform(login("disabled.user", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号已停用，不能登录"));
        mvc.perform(login("no.grant", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号没有可用授权，不能登录"));
        mvc.perform(login("wrong.scope", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号没有可用授权，不能登录"));
        mvc.perform(login("13800000002", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("school.admin"))
                .andExpect(jsonPath("$.data.grants[0].roleCode").value("SCHOOL_ADMIN"));
    }

    @Test
    void smsCodeOnlyServesExistingMobileAndNeverCreatesAccount() throws Exception {
        mvc.perform(post("/api/auth/sms-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"13900000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该手机号未注册，不能使用验证码登录"));
        mvc.perform(post("/api/auth/sms-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"123\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/sms-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"13800000002\"}"))
                .andExpect(status().isOk());
        // 验证码入口的任何路径都不得创建新账号。
        assertEquals(8, count("SELECT COUNT(*) FROM sys_user"));
    }

    @Test
    void smsLoginChecksCodeStatusGrantAndFirstChangeRules() throws Exception {
        mvc.perform(post("/api/auth/sms-login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"13900000000\",\"code\":\"123456\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("该手机号未注册，不能使用验证码登录"));
        assertEquals(8, count("SELECT COUNT(*) FROM sys_user"));
        mvc.perform(post("/api/auth/sms-login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"13800000002\",\"code\":\"000000\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("验证码错误"));
        mvc.perform(post("/api/auth/sms-login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"13800000005\",\"code\":\"123456\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号已停用，不能登录"));
        mvc.perform(post("/api/auth/sms-login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"13800000006\",\"code\":\"123456\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号没有可用授权，不能登录"));
        var result = mvc.perform(post("/api/auth/sms-login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"13800000002\",\"code\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("school.admin"))
                .andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("school.admin"));
        // 验证码登录不绕过首次改密：mustChangePassword 照常返回，未改密仍被限制。
        var admin = mvc.perform(post("/api/auth/sms-login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"13800000001\",\"code\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(true))
                .andReturn();
        var adminSession = (MockHttpSession) admin.getRequest().getSession(false);
        mvc.perform(get("/api/users/page?page=1&size=10").session(adminSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("请先修改密码"));
    }

    @Test
    void firstLoginCanOnlyChangePasswordAndRefreshSession() throws Exception {
        MockHttpSession session = sessionOf("platform.admin");
        mvc.perform(get("/api/users/page?page=1&size=10").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("请先修改密码"));
        mvc.perform(put("/api/auth/grant").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantId\":1}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/auth/password").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"wrong-pass\",\"newPassword\":\"NewPass99\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/auth/password").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/auth/password").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + PASSWORD + "\",\"newPassword\":\"NewPass99\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(false));
        String stored = jdbc.queryForObject(
                "SELECT password_hash FROM sys_user WHERE username='platform.admin'", String.class);
        assertTrue(ENCODER.matches("NewPass99", stored));
        assertFalse(stored.contains("NewPass99"));
        assertEquals(0, flag("platform.admin"));
        assertEquals(1L, version("platform.admin"));
        assertEquals(1, count("SELECT COUNT(*) FROM sys_audit_log WHERE action='PASSWORD_CHANGED'"));
        mvc.perform(get("/api/users/page?page=1&size=10").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(8));
    }

    @Test
    void passwordChangeInvalidatesOtherSessions() throws Exception {
        MockHttpSession current = sessionOf("school.admin");
        MockHttpSession other = sessionOf("school.admin");
        mvc.perform(put("/api/auth/password").session(current).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + PASSWORD + "\",\"newPassword\":\"NewPass99\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").session(other)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").session(current))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(false));
    }

    @Test
    void lowerRolesCannotManageAccountsAndCanSwitchOwnGrant() throws Exception {
        for (String username : List.of("school.admin", "college.admin", "class.teacher", "student.one")) {
            mvc.perform(get("/api/users/page?page=1&size=10").session(sessionOf(username)))
                    .andExpect(status().isForbidden());
        }
        long studentId = id("student.one");
        List<Long> grants = jdbc.queryForList(
                "SELECT id FROM sys_user_role WHERE user_id=? ORDER BY id", Long.class, studentId);
        MockHttpSession session = sessionOf("student.one");
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.data.activeGrantId").value(grants.get(0)))
                .andExpect(jsonPath("$.data.grants[0].roleCode").value("STUDENT"));
        mvc.perform(put("/api/auth/grant").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantId\":" + grants.get(1) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeGrantId").value(grants.get(1)))
                .andExpect(jsonPath("$.data.grants[1].roleCode").value("TEACHER"));
        mvc.perform(put("/api/auth/grant").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantId\":999999}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void disableAndResetKeepHistoryAndBlockReuse() throws Exception {
        MockHttpSession admin = changedAdmin();
        long studentId = id("student.one");
        MockHttpSession student = sessionOf("student.one");
        mvc.perform(put("/api/users/" + id("platform.admin") + "/status").session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/users/" + studentId + "/status").session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/users/" + studentId + "/status").session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isConflict());
        assertEquals("DISABLED", jdbc.queryForObject(
                "SELECT user_status FROM sys_user WHERE id=?", String.class, studentId));
        mvc.perform(get("/api/auth/me").session(student)).andExpect(status().isUnauthorized());
        mvc.perform(login("student.one", PASSWORD)).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/users/" + studentId + "/status").session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/users/" + studentId + "/password").session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/users/" + studentId + "/password").session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"NewPass99\"}"))
                .andExpect(status().isOk());
        assertEquals(1, flag("student.one"));
        assertEquals(1, count("SELECT COUNT(*) FROM sys_user WHERE id=" + studentId));
        assertEquals(1, count("SELECT COUNT(*) FROM sys_audit_log WHERE action='PASSWORD_RESET' AND biz_id=" + studentId));
        mvc.perform(login("student.one", PASSWORD)).andExpect(status().isUnauthorized());
        MockHttpSession reset = sessionOf("student.one", "NewPass99");
        mvc.perform(get("/api/users/page?page=1&size=10").session(reset)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users/page?page=0&size=10").session(admin)).andExpect(status().isBadRequest());
        // A3 增加了 PUT /api/users/{id}，同一路径的 GET 应返回 405，而未注册路径才是 404。
        mvc.perform(get("/api/users/999999").session(admin))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value(405));
        mvc.perform(get("/api/unknown").session(admin))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(404));
        mvc.perform(post("/api/auth/logout").session(admin).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(nullValue()));
        mvc.perform(get("/api/auth/me").session(admin)).andExpect(status().isUnauthorized());
    }

    private int flag(String username) {
        return jdbc.queryForObject(
                "SELECT must_change_password FROM sys_user WHERE username=?", Integer.class, username);
    }

    private long version(String username) {
        return jdbc.queryForObject(
                "SELECT auth_version FROM sys_user WHERE username=?", Long.class, username);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
