package edu.platform.core.auth;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 所有公共模块共享真实 MySQL 测试上下文；每个用例都从相同组织和账号开始。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class CoreIntegrationTest {
    protected static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();
    protected static final String PASSWORD = "ChangeMe1";
    private static final String HASH = ENCODER.encode(PASSWORD);

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcTemplate jdbc;
    @Value("classpath*:db/modules/*/reset.sql") private Resource[] moduleResets;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) throws SQLException {
        String host = System.getenv().getOrDefault("TEST_DB_HOST", "127.0.0.1");
        String port = System.getenv().getOrDefault("TEST_DB_PORT", "33769");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "root");
        String password = System.getenv().getOrDefault("TEST_DB_PASSWORD", "");
        String server = "jdbc:mysql://" + host + ":" + port + "/";
        String params = "?characterEncoding=UTF-8&connectTimeout=2000";
        // 固定测试库名，不读取业务 DB_URL；每个新 Spring 上下文只初始化一次。
        try (var connection = DriverManager.getConnection(server + params, user, password);
             var statement = connection.createStatement()) {
            statement.executeUpdate("DROP DATABASE IF EXISTS teaching_auth_test");
            statement.executeUpdate("CREATE DATABASE teaching_auth_test CHARACTER SET utf8mb4");
        }
        registry.add("spring.datasource.url", () -> server + "teaching_auth_test" + params);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> password);
    }

    @BeforeEach
    protected void reseed() {
        // 各方向测试资源自行声明外键清理顺序；移除方向目录后公共测试无需引用其表。
        for (Resource reset : moduleResets) {
            new ResourceDatabasePopulator(reset).execute(jdbc.getDataSource());
        }
        jdbc.update("DELETE FROM sys_registration_invite");
        jdbc.update("DELETE FROM sys_file");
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

    protected MockHttpSession changedAdmin() throws Exception {
        MockHttpSession session = sessionOf("platform.admin");
        mvc.perform(put("/api/auth/password").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + PASSWORD + "\",\"newPassword\":\"NewPass99\"}"))
                .andExpect(status().isOk());
        return session;
    }

    protected MockHttpSession sessionOf(String username) throws Exception {
        return sessionOf(username, PASSWORD);
    }

    protected MockHttpSession sessionOf(String username, String password) throws Exception {
        var result = mvc.perform(login(username, password)).andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        return session;
    }

    protected MockHttpServletRequestBuilder login(String account, String password) {
        return post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"account\":\"" + account + "\",\"password\":\"" + password + "\"}");
    }

    private long user(String username, String mobile, String status, boolean mustChange,
                      Long schoolId, long orgId, String studentNo) {
        jdbc.update("""
                INSERT INTO sys_user
                (username, mobile, real_name, password_hash, user_status, must_change_password,
                 school_id, org_id, student_no, school_status)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, username, mobile, "测试" + username, HASH, status, mustChange, schoolId, orgId, studentNo,
                studentNo == null ? null : "IN_SCHOOL");
        return id(username);
    }

    private void grant(long userId, long roleId, long orgId) {
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id, scope_org_id) VALUES (?,?,?)",
                userId, roleId, orgId);
    }

    protected long id(String username) {
        return jdbc.queryForObject("SELECT id FROM sys_user WHERE username=?", Long.class, username);
    }
}
