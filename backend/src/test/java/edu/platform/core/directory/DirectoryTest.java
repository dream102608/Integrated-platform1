package edu.platform.core.directory;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import edu.platform.core.auth.CoreIntegrationTest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 用真实 MySQL 校验事务、唯一键及授权关系；工作簿在内存中生成，不依赖本机文件。 */
class DirectoryTest extends CoreIntegrationTest {
    private static final String DIRECTORY = "/api/users/directory";
    private static final String STUDENT = """
            {"username":"student.new","realName":"演示新生","mobile":"13800000008","orgId":4,
             "roleCode":"STUDENT","studentNo":"0008","password":"ChangeMe1"}
            """;

    @Test
    void directoryUsesOnlyCurrentGrantBeforePagingAndHidesOtherMobiles() throws Exception {
        MockHttpSession student = sessionOf("student.one");
        mvc.perform(get(DIRECTORY).session(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].username").value("student.one"))
                .andExpect(jsonPath("$.data.records[0].roleCodes", contains("STUDENT", "TEACHER")))
                .andExpect(jsonPath("$.data.records[0].editable").value(false))
                .andExpect(jsonPath("$.data.records[0].passwordHash").doesNotExist());
        mvc.perform(get(DIRECTORY).param("keyword", "teacher").session(student))
                .andExpect(jsonPath("$.data.total").value(0));
        long grant = jdbc.queryForObject(
                "SELECT id FROM sys_user_role WHERE user_id=? AND role_id=4", Long.class, id("student.one"));
        mvc.perform(put("/api/auth/grant").session(student).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantId\":" + grant + "}"))
                .andExpect(status().isOk());
        mvc.perform(get(DIRECTORY).session(student).param("size", "1"))
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.records.length()").value(1))
                .andExpect(jsonPath("$.data.records[0].username").value("class.teacher"))
                .andExpect(jsonPath("$.data.records[0].mobile").value(nullValue()));
        mvc.perform(get(DIRECTORY).session(student).param("keyword", "S0001"))
                .andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(get(DIRECTORY).session(student).param("keyword", "%"))
                .andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get(DIRECTORY).session(student).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get(DIRECTORY).session(student).param("page", "0")).andExpect(status().isBadRequest());

        // 同一基线有多授权、无授权和停用账号；统计口径是人数而不是授权条数。
        mvc.perform(get(DIRECTORY).session(sessionOf("college.admin")))
                .andExpect(jsonPath("$.data.total").value(4));
        mvc.perform(get(DIRECTORY).session(sessionOf("school.admin")))
                .andExpect(jsonPath("$.data.total").value(7));
        mvc.perform(get(DIRECTORY).session(changedAdmin()))
                .andExpect(jsonPath("$.data.total").value(8));
    }

    @Test
    void createPersistsSchoolGrantInitialPasswordAndAudit() throws Exception {
        MockHttpSession college = sessionOf("college.admin");
        mvc.perform(create(college, STUDENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        long user = id("student.new");
        assertEquals(1, count("""
                SELECT COUNT(*) FROM sys_user u JOIN sys_user_role r ON u.id=r.user_id
                WHERE u.id=? AND school_id=2 AND org_id=4 AND student_no='0008'
                  AND school_status='IN_SCHOOL' AND must_change_password=1
                  AND r.role_id=5 AND r.scope_org_id=4
                """, user));
        assertEquals(1, count("""
                SELECT COUNT(*) FROM sys_audit_log WHERE actor_user_id=? AND action='USER_CREATED'
                  AND biz_type='USER' AND biz_id=?
                """, id("college.admin"), user));
        String hash = jdbc.queryForObject("SELECT password_hash FROM sys_user WHERE id=?", String.class, user);
        assertTrue(ENCODER.matches(PASSWORD, hash));
        mvc.perform(get(DIRECTORY).session(sessionOf("13800000008"))).andExpect(status().isForbidden());
        mvc.perform(get(DIRECTORY).session(college).param("keyword", "新生"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].orgName").value("软件1班"))
                .andExpect(jsonPath("$.data.records[0].mobile").value("13800000008"))
                .andExpect(jsonPath("$.data.records[0].editable").value(true));
    }

    @Test
    void creationRejectsInvalidDataWrongRoleAndWrongOrganization() throws Exception {
        MockHttpSession school = sessionOf("school.admin");
        for (String invalid : List.of(STUDENT.replace("student.new", "13800000009"),
                STUDENT.replace("演示新生", "  "), STUDENT.replace("13800000008", "23800000008"),
                STUDENT.replace("\"0008\"", "\"\""),
                STUDENT.replace("ChangeMe1", "short"), STUDENT.replace(":4,", ":3,"))) {
            mvc.perform(create(school, invalid)).andExpect(status().isBadRequest());
        }
        mvc.perform(create(sessionOf("class.teacher"), STUDENT)).andExpect(status().isForbidden());
        mvc.perform(create(school, STUDENT.replace("STUDENT", "SCHOOL_ADMIN")))
                .andExpect(status().isForbidden());
        mvc.perform(create(sessionOf("college.admin"), STUDENT.replace("STUDENT", "COLLEGE_ADMIN")))
                .andExpect(status().isForbidden());
        mvc.perform(create(school, STUDENT.replace("13800000008", "13800000002")))
                .andExpect(status().isConflict());
        assertEquals(0, count("SELECT COUNT(*) FROM sys_user WHERE username='student.new'"));
        assertEquals(0, count("SELECT COUNT(*) FROM sys_audit_log"));
    }

    @Test
    void adminsCanCreateOnlyMatchingSubordinatesAndStudentNumbersAreUniquePerSchool() throws Exception {
        otherSchool();
        MockHttpSession platform = changedAdmin();
        MockHttpSession school = sessionOf("school.admin");
        String account = """
                {"username":"new.admin","realName":"演示管理员","orgId":5,
                 "roleCode":"SCHOOL_ADMIN","password":"ChangeMe1"}
                """;
        mvc.perform(create(platform, account)).andExpect(status().isOk());
        mvc.perform(create(school, account.replace("new.admin", "new.college")
                        .replace("SCHOOL_ADMIN", "COLLEGE_ADMIN").replace(":5,", ":3,")))
                .andExpect(status().isOk());
        mvc.perform(create(sessionOf("college.admin"), account.replace("new.admin", "new.teacher")
                        .replace("SCHOOL_ADMIN", "TEACHER").replace(":5,", ":4,")))
                .andExpect(status().isOk());
        for (String username : List.of("new.admin", "new.college", "new.teacher")) {
            mvc.perform(get("/api/auth/me").session(sessionOf(username)))
                    .andExpect(jsonPath("$.data.mustChangePassword").value(true));
        }
        String sameNumber = STUDENT.replace("\"0008\"", "\"S0001\"");
        mvc.perform(create(school, sameNumber)).andExpect(status().isConflict());
        String other = sameNumber.replace(":4,", ":7,");
        mvc.perform(create(school, other)).andExpect(status().isForbidden());
        mvc.perform(create(platform, other)).andExpect(status().isOk());
        mvc.perform(get(DIRECTORY).session(school).param("keyword", "student.new"))
                .andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(edit(school, "student.new", "LEFT")).andExpect(status().isForbidden());
        assertEquals(2, count("SELECT COUNT(*) FROM sys_user WHERE student_no='S0001'"));
    }

    @Test
    void editRequiresEveryRoleToBeLowerAndDoesNotDisableStudentsWhoLeave() throws Exception {
        MockHttpSession college = sessionOf("college.admin");
        mvc.perform(edit(sessionOf("class.teacher"), "student.one", "LEFT")).andExpect(status().isForbidden());
        mvc.perform(edit(college, "college.admin", null)).andExpect(status().isForbidden());
        mvc.perform(edit(college, "class.teacher", "LEFT")).andExpect(status().isBadRequest());
        mvc.perform(edit(college, "student.one", null)).andExpect(status().isBadRequest());
        mvc.perform(put("/api/users/{id}", id("student.one")).session(college)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"realName":"不应写入","mobile":"13800000004","schoolStatus":"LEFT"}
                        """))
                .andExpect(status().isConflict());
        assertEquals(1, count("SELECT COUNT(*) FROM sys_user WHERE username='student.one' AND school_status='IN_SCHOOL'"));
        mvc.perform(edit(college, "student.one", "LEFT")).andExpect(status().isOk());
        mvc.perform(get(DIRECTORY).session(sessionOf("student.one")))
                .andExpect(jsonPath("$.data.records[0].schoolStatus").value("LEFT"))
                .andExpect(jsonPath("$.data.records[0].userStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.data.records[0].realName").value("更新姓名"));
        assertEquals(1, count("SELECT COUNT(*) FROM sys_audit_log WHERE action='USER_UPDATED' AND biz_id=?",
                id("student.one")));
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id,scope_org_id) VALUES (?,3,3)", id("student.one"));
        mvc.perform(get(DIRECTORY).session(college).param("keyword", "student.one"))
                .andExpect(jsonPath("$.data.records[0].editable").value(false));
        mvc.perform(edit(college, "student.one", "IN_SCHOOL")).andExpect(status().isForbidden());
        mvc.perform(edit(sessionOf("school.admin"), "student.one", "IN_SCHOOL")).andExpect(status().isOk());
        assertEquals(3, count("SELECT COUNT(*) FROM sys_user_role WHERE user_id=?", id("student.one")));
    }

    @Test
    void concurrentCreatesCommitExactlyOneAccountGrantAndAudit() throws Exception {
        MockHttpSession school = sessionOf("school.admin");
        MockHttpSession college = sessionOf("college.admin");
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> mvc.perform(create(school, STUDENT)).andReturn().getResponse().getStatus());
            var second = pool.submit(() -> mvc.perform(create(college, STUDENT)).andReturn().getResponse().getStatus());
            assertEquals(List.of(200, 409), Stream.of(first.get(15, TimeUnit.SECONDS),
                    second.get(15, TimeUnit.SECONDS)).sorted().toList());
        } finally {
            pool.shutdownNow();
        }
        long user = id("student.new");
        assertEquals(1, count("SELECT COUNT(*) FROM sys_user_role WHERE user_id=?", user));
        assertEquals(1, count("SELECT COUNT(*) FROM sys_audit_log WHERE biz_id=? AND biz_type='USER'", user));
    }

    @Test
    void importReportsOriginalRowNumbersCommitsValidRowsAndRejectsReplay() throws Exception {
        MockHttpSession school = sessionOf("school.admin");
        byte[] bytes = workbook(sheet -> {
            text(sheet, 1, "first.new", "导入甲", "0005", "");
            // 第 3 行缺失；接下来分别是同校学号冲突、数字学号和非法手机号。
            text(sheet, 3, "dup.new", "导入乙", "S0001", "");
            text(sheet, 4, "number.new", "导入丙");
            sheet.getRow(4).createCell(2).setCellValue(100);
            text(sheet, 5, "mobile.new", "导入丁", "0006", "abc");
            text(sheet, 6, "last.new", "导入戊", "0006");
        });
        mvc.perform(upload(school, bytes, 4))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batchId").value(jdbc.queryForObject(
                        "SELECT id FROM sys_audit_log WHERE action='STUDENT_IMPORT' AND actor_user_id=?",
                        Long.class, id("school.admin"))))
                .andExpect(jsonPath("$.data.successCount").value(2))
                .andExpect(jsonPath("$.data.failedCount").value(4))
                .andExpect(jsonPath("$.data.errors[*].rowNo", contains(3, 4, 5, 6)))
                .andExpect(jsonPath("$.data.errors[0].message", containsString("空行")))
                .andExpect(jsonPath("$.data.errors[1].message", containsString("学号已存在")))
                .andExpect(jsonPath("$.data.errors[2].message", containsString("文本")));
        assertEquals(2, count("""
                SELECT COUNT(*) FROM sys_user WHERE student_no IN ('0005','0006')
                  AND school_id=2 AND org_id=4 AND school_status='IN_SCHOOL' AND mobile IS NULL
                """));
        mvc.perform(get("/api/auth/me").session(sessionOf("last.new")))
                .andExpect(jsonPath("$.data.grants[0].roleCode").value("STUDENT"));
        mvc.perform(upload(school, bytes, 4))
                .andExpect(jsonPath("$.data.successCount").value(0))
                .andExpect(jsonPath("$.data.failedCount").value(6));
        assertEquals(2, count("SELECT COUNT(*) FROM sys_audit_log WHERE action='STUDENT_IMPORT' AND biz_id=4"));
        assertEquals(2, count("SELECT COUNT(*) FROM sys_audit_log WHERE action='USER_CREATED'"));
    }

    @Test
    void invalidTemplateSizeOrScopeDoesNotStartBatch() throws Exception {
        otherSchool();
        MockHttpSession school = sessionOf("school.admin");
        byte[] valid = workbook(sheet -> text(sheet, 1, "first.new", "导入甲", "0005"));
        mvc.perform(upload(sessionOf("student.one"), valid, 4)).andExpect(status().isForbidden());
        mvc.perform(upload(school, valid, 7)).andExpect(status().isForbidden());
        mvc.perform(upload(school, valid, 3)).andExpect(status().isBadRequest());
        for (byte[] invalid : List.of(new byte[]{1, 2}, new byte[2 * 1024 * 1024 + 1],
                workbook(sheet -> sheet.getRow(0).getCell(0).setCellValue("账号")),
                workbook(sheet -> text(sheet, 201, "too.many", "超出行数", "0009")))) {
            mvc.perform(upload(school, invalid, 4)).andExpect(status().isBadRequest());
        }
        assertEquals(0, count("SELECT COUNT(*) FROM sys_audit_log"));
        assertEquals(8, count("SELECT COUNT(*) FROM sys_user"));
    }

    private void otherSchool() {
        jdbc.update("""
                INSERT INTO sys_org(id,parent_id,org_type,org_code,org_name) VALUES
                (5,1,'SCHOOL','S02','另一学校'),(6,5,'COLLEGE','C02','另一学院'),(7,6,'CLASS','CL02','另一班级')
                """);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private MockHttpServletRequestBuilder create(MockHttpSession actor, String body) {
        return post("/api/users").session(actor).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder edit(MockHttpSession actor, String username, String status) {
        String value = status == null ? "null" : "\"" + status + "\"";
        return put("/api/users/{id}", id(username)).session(actor).contentType(MediaType.APPLICATION_JSON)
                .content("{\"realName\":\"更新姓名\",\"mobile\":null,\"schoolStatus\":" + value + "}");
    }

    private MockHttpServletRequestBuilder upload(MockHttpSession actor, byte[] bytes, int orgId) {
        return multipart("/api/users/import")
                .file(new MockMultipartFile("file", "students.xlsx", "application/octet-stream", bytes))
                .param("orgId", String.valueOf(orgId)).param("password", PASSWORD).session(actor);
    }

    private byte[] workbook(Consumer<Sheet> fill) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("学生");
            text(sheet, 0, "用户名", "姓名", "学号", "手机号");
            fill.accept(sheet);
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private void text(Sheet sheet, int index, String... values) {
        Row row = sheet.createRow(index);
        for (int i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
