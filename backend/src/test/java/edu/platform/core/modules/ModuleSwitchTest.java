package edu.platform.core.modules;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import edu.platform.core.auth.CoreIntegrationTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** 使用真实条件装配重新启动应用，不修改数据库开关或删除已关闭模块的数据。 */
class ModuleSwitchTest {
    @Nested
    @TestPropertySource(properties = {"modules.course.enabled=false", "modules.practice.enabled=true",
            "modules.resource.enabled=false"})
    class PracticeOnly extends CoreIntegrationTest {
        @Test
        void courseRemoved() throws Exception {
            var student = sessionOf("student.one");
            mvc.perform(get("/api/dashboard").session(student))
                    .andExpect(jsonPath("$.data.modules", contains("practice")))
                    .andExpect(jsonPath("$.data.summaries.practice.pending").value(0))
                    .andExpect(jsonPath("$.data.summaries.course").doesNotExist());
            mvc.perform(get("/api/practice/projects").session(student)).andExpect(status().isOk());
            mvc.perform(get("/api/course/courses").session(student)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("业务模块未启用或接口不存在"));
        }
    }

    @Nested
    @TestPropertySource(properties = {"modules.practice.enabled=false", "modules.course.enabled=true",
            "modules.resource.enabled=false"})
    class CourseOnly extends CoreIntegrationTest {
        @Test
        void practiceRemoved() throws Exception {
            var student = sessionOf("student.one");
            mvc.perform(get("/api/dashboard").session(student))
                    .andExpect(jsonPath("$.data.modules", contains("course")))
                    .andExpect(jsonPath("$.data.summaries.course.pending").value(0))
                    .andExpect(jsonPath("$.data.summaries.practice").doesNotExist());
            mvc.perform(get("/api/course/courses").session(student)).andExpect(status().isOk());
            mvc.perform(get("/api/practice/projects").session(student)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("业务模块未启用或接口不存在"));
        }
    }

    @Nested
    @TestPropertySource(properties = {"modules.practice.enabled=false", "modules.course.enabled=false",
            "modules.resource.enabled=false"})
    class CoreOnly extends CoreIntegrationTest {
        @Test
        void dashboardDoesNotRequireBusinessTables() throws Exception {
            var teacher = sessionOf("class.teacher");
            mvc.perform(get("/api/dashboard").session(teacher))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.userCount").value(3))
                    .andExpect(jsonPath("$.data.modules").isEmpty())
                    .andExpect(jsonPath("$.data.summaries").isEmpty());
        }
    }
}
