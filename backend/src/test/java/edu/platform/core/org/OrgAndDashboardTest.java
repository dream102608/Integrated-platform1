package edu.platform.core.org;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.platform.core.auth.CoreIntegrationTest;
import edu.platform.core.modules.ModuleEntry;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

class OrgAndDashboardTest extends CoreIntegrationTest {
    @Autowired ObjectMapper json;
    @Autowired(required=false) List<ModuleEntry> modules = List.of();

    @Test
    void createsAllLevelsAndPreservesClassReferencesOnMove() throws Exception {
        var admin = changedAdmin();
        var school = sessionOf("school.admin");
        var college = sessionOf("college.admin");
        long anotherSchool = create(admin, 1, "S02", "第二学校", "SCHOOL");
        long newCollege = create(school, 2, "C02", "管理学院", "COLLEGE");
        create(college, 3, "CL02", "软件二班", "CLASS");
        // 跨学院调整前后同一个学院管理员的可见人数应实时变化；班级、人员和授权 ID 不变。
        mvc.perform(get("/api/dashboard").session(college))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.userCount").value(4));
        mvc.perform(put("/api/orgs/4").session(school).contentType(MediaType.APPLICATION_JSON)
                        .content(input(newCollege, "CL01", "管理一班")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(4))
                .andExpect(jsonPath("$.data.parentId").value(newCollege));
        mvc.perform(get("/api/dashboard").session(college))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.userCount").value(1));
        mvc.perform(get("/api/orgs/tree").session(sessionOf("class.teacher")))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].orgName").value("管理一班"));
        assertEquals(4L, jdbc.queryForObject("SELECT org_id FROM sys_user WHERE username='student.one'", Long.class));
        mvc.perform(put("/api/orgs/3").session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(input(anotherSchool, "C01", "非法跨校")))
                .andExpect(status().isConflict());
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM sys_audit_log WHERE biz_type='ORG'", Integer.class));
    }

    @Test
    void rejectsInvalidParentsDuplicateCodesAndForeignOrganizations() throws Exception {
        var school = sessionOf("school.admin");
        for (String username : new String[]{"class.teacher", "student.one", "platform.admin"}) {
            mvc.perform(post("/api/orgs").session(sessionOf(username)).contentType(MediaType.APPLICATION_JSON)
                            .content(input(3, "X", "受限")))
                    .andExpect(status().isForbidden());
        }
        var otherSchool = create(changedAdmin(), 1, "other", "其他学校", "SCHOOL");
        mvc.perform(post("/api/orgs").session(school).contentType(MediaType.APPLICATION_JSON)
                        .content(input(otherSchool, "X", "跨校")))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/orgs/2").session(school).contentType(MediaType.APPLICATION_JSON)
                        .content(input(1, "X", "修改授权根")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/orgs").session(school).contentType(MediaType.APPLICATION_JSON)
                        .content(input(2, "c01", "同级编码重复")))
                .andExpect(status().isConflict());
        for (String body : new String[]{"{}", input(2, " ", "空编码"), input(2, "*", "格式"),
                input(2, "A", "  "), input(4, "A", "非法下级")}) {
            mvc.perform(post("/api/orgs").session(school).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(put("/api/orgs/4").session(school).contentType(MediaType.APPLICATION_JSON)
                        .content(input(2, "X", "错误层级"))).andExpect(status().isBadRequest());
        assertEquals(5, jdbc.queryForObject("SELECT COUNT(*) FROM sys_org", Integer.class));
    }

    @Test
    void dashboardTracksActiveGrantAndActualAccounts() throws Exception {
        var student = sessionOf("student.one");
        mvc.perform(get("/api/dashboard").session(student))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.userCount").value(1))
                .andExpect(jsonPath("$.data.pendingPasswordCount").value(nullValue()))
                .andExpect(jsonPath("$.data.modules", contains(modules.stream()
                        .map(ModuleEntry::id).sorted().toArray(String[]::new))));
        Long grant = jdbc.queryForObject("SELECT id FROM sys_user_role WHERE role_id=4 AND user_id=?",
                Long.class, id("student.one"));
        mvc.perform(put("/api/auth/grant").session(student).contentType(MediaType.APPLICATION_JSON)
                .content("{\"grantId\":" + grant + "}")).andExpect(status().isOk());
        mvc.perform(get("/api/dashboard").session(student))
                .andExpect(jsonPath("$.data.userCount").value(3))
                .andExpect(jsonPath("$.data.activeCount").value(2))
                .andExpect(jsonPath("$.data.studentCount").value(2));
        var admin = changedAdmin();
        mvc.perform(get("/api/dashboard").session(admin))
                .andExpect(jsonPath("$.data.orgCount").value(4))
                .andExpect(jsonPath("$.data.userCount").value(8))
                .andExpect(jsonPath("$.data.pendingPasswordCount").value(0))
                .andExpect(jsonPath("$.data.recentActions[0].action").value("PASSWORD_CHANGED"));
        mvc.perform(post("/api/users").session(admin).contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"new.student","realName":"新增学生","orgId":4,"roleCode":"STUDENT",
                 "studentNo":"NEW0001","password":"ChangeMe1"}
                """)).andExpect(status().isOk());
        mvc.perform(get("/api/dashboard").session(admin))
                .andExpect(jsonPath("$.data.userCount").value(9))
                .andExpect(jsonPath("$.data.pendingPasswordCount").value(1));
    }

    @Test
    void disabledAncestorInvalidatesExistingGrant() throws Exception {
        var teacher = sessionOf("class.teacher");
        jdbc.update("UPDATE sys_org SET status='DISABLED' WHERE id=2");
        mvc.perform(get("/api/dashboard").session(teacher)).andExpect(status().isUnauthorized());
        mvc.perform(login("student.one", PASSWORD)).andExpect(status().isUnauthorized());
    }

    private long create(MockHttpSession actor, long parent, String code, String name, String type) throws Exception {
        var response = mvc.perform(post("/api/orgs").session(actor).contentType(MediaType.APPLICATION_JSON)
                        .content(input(parent, code, name)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.orgType").value(type))
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).at("/data/id").longValue();
    }

    private String input(long parent, String code, String name) throws Exception {
        return json.writeValueAsString(new OrgService.Input(parent, code, name));
    }
}
