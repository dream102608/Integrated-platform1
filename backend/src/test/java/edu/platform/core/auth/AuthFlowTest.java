package edu.platform.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFlowTest {
    private static final PasswordEncoder ENCODER = new BCryptPasswordEncoder();
    private static final String PASSWORD = "ChangeMe1";
    private static final String HASH = ENCODER.encode(PASSWORD);
    private static final String DB_HOST = System.getenv().getOrDefault("TEST_DB_HOST", "127.0.0.1");
    private static final String DB_PORT = System.getenv().getOrDefault("TEST_DB_PORT", "33769");
    private static final String DB_USER = System.getenv().getOrDefault("TEST_DB_USER", "root");
    private static final String DB_PASSWORD = System.getenv().getOrDefault("TEST_DB_PASSWORD", "");
    private static final String JDBC_PARAMS =
            "characterEncoding=UTF-8&allowPublicKeyRetrieval=true&useSSL=false&connectTimeout=2000";

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () ->
                "jdbc:mysql://" + DB_HOST + ":" + DB_PORT + "/teaching_auth_test?" + JDBC_PARAMS);
        registry.add("spring.datasource.username", () -> DB_USER);
        registry.add("spring.datasource.password", () -> DB_PASSWORD);
    }

    static {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:mysql://" + DB_HOST + ":" + DB_PORT + "/?" + JDBC_PARAMS, DB_USER, DB_PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("DROP DATABASE IF EXISTS teaching_auth_test");
            statement.executeUpdate("""
                    CREATE DATABASE teaching_auth_test
                    CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "测试数据库不可用：请先启动 " + DB_HOST + ":" + DB_PORT + " 的 MySQL 8", exception);
        }
    }

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void reseed() {
        jdbc.update("DELETE FROM sys_audit_log");
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("DELETE FROM sys_org WHERE org_type = 'CLASS'");
        jdbc.update("DELETE FROM sys_org WHERE org_type = 'COLLEGE'");
        jdbc.update("DELETE FROM sys_org WHERE org_type = 'SCHOOL'");
        jdbc.update("""
                INSERT INTO sys_org (id, parent_id, org_type, org_code, org_name) VALUES
                (2, 1, 'SCHOOL', 'S01', '示范学校'),
                (3, 2, 'COLLEGE', 'C01', '计算机学院'),
                (4, 3, 'CLASS', 'CL01', '软件1班')
                """);
        long admin = user("platform.admin", "13800000001", "ACTIVE", true, null, 1, null);
        long school = user("school.admin", "13800000002", "ACTIVE", false, 2L, 2, null);
        long college = user("college.admin", "13800000003", "ACTIVE", false, 2L, 3, null);
        long teacher = user("class.teacher", "13800000004", "ACTIVE", false, 2L, 4, null);
        long student = user("student.one", null, "ACTIVE", false, 2L, 4, "S0001");
        long disabled = user("disabled.user", "13800000005", "DISABLED", false, 2L, 4, "S0002");
        user("no.grant", "13800000006", "ACTIVE", false, 2L, 2, null);
        long wrongScope = user("wrong.scope", "13800000007", "ACTIVE", false, 2L, 2, null);
        grant(admin, 1, 1);
        grant(school, 2, 2);
        grant(college, 3, 3);
        grant(teacher, 4, 4);
        grant(student, 5, 4);
        grant(student, 4, 4);
        grant(disabled, 5, 4);
        grant(wrongScope, 1, 2);
    }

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
        mvc.perform(get("/api/users/999999").session(admin)).andExpect(status().isNotFound());
        mvc.perform(post("/api/auth/logout").session(admin).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(nullValue()));
        mvc.perform(get("/api/auth/me").session(admin)).andExpect(status().isUnauthorized());
    }

    private MockHttpSession changedAdmin() throws Exception {
        MockHttpSession session = sessionOf("platform.admin");
        mvc.perform(put("/api/auth/password").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + PASSWORD + "\",\"newPassword\":\"NewPass99\"}"))
                .andExpect(status().isOk());
        return session;
    }

    private MockHttpSession sessionOf(String username) throws Exception {
        return sessionOf(username, PASSWORD);
    }

    private MockHttpSession sessionOf(String username, String password) throws Exception {
        MvcResult result = mvc.perform(login(username, password)).andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        return session;
    }

    private org.springframework.test.web.servlet.RequestBuilder login(String account, String password) {
        return post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"account\":\"" + account + "\",\"password\":\"" + password + "\"}");
    }

    private long user(String username, String mobile, String status, boolean mustChange,
                      Long schoolId, long orgId, String studentNo) {
        jdbc.update("""
                INSERT INTO sys_user
                (username, mobile, real_name, password_hash, user_status, must_change_password,
                 school_id, org_id, student_no)
                VALUES (?,?,?,?,?,?,?,?,?)
                """, username, mobile, "测试" + username, HASH, status, mustChange, schoolId, orgId, studentNo);
        return id(username);
    }

    private void grant(long userId, long roleId, long orgId) {
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id, scope_org_id) VALUES (?,?,?)",
                userId, roleId, orgId);
    }

    private long id(String username) {
        return jdbc.queryForObject("SELECT id FROM sys_user WHERE username=?", Long.class, username);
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
