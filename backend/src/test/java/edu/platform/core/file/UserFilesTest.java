package edu.platform.core.file;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.platform.core.auth.Access;
import edu.platform.core.auth.CoreIntegrationTest;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

class UserFilesTest extends CoreIntegrationTest {
    @TempDir static Path root;
    @Autowired private ObjectMapper json;
    @Autowired private UserFileService service;
    @Autowired private TransactionTemplate transactions;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("platform.file-root", () -> root.toString());
    }

    @AfterEach
    void cleanFiles() throws IOException {
        // 只清理本测试类由 JUnit 独立分配的目录，绝不读取开发机配置的附件目录。
        try (var files = Files.list(root)) {
            for (Path file : files.toList()) Files.delete(file);
        }
    }

    @Test
    void uploadPersistsOwnerUploaderAuditAndOriginalBytes() throws Exception {
        long owner = id("student.one");
        long uploader = id("college.admin");
        byte[] bytes = image("png");
        long fileId = upload(sessionOf("college.admin"), owner, "个人 资料.PNG", bytes);
        String key = jdbc.queryForObject("""
                SELECT storage_key FROM sys_file WHERE id=? AND uploader_id=? AND biz_type='USER'
                AND biz_id=? AND content_type='image/png' AND checksum=SHA2(?, 256)
                """, String.class, fileId, uploader, owner, bytes);
        assertArrayEquals(bytes, Files.readAllBytes(root.resolve(key)));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log WHERE actor_user_id=? AND action='FILE_UPLOADED'
                AND biz_type='FILE' AND biz_id=?
                """, Integer.class, uploader, fileId));

        MockHttpSession student = sessionOf("student.one");
        long secondId = upload(student, owner, "个人 资料.PNG", bytes);
        assertNotEquals(fileId, secondId);
        mvc.perform(get("/api/files?userId={id}", owner).session(sessionOf("student.one")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].id").value(secondId))
                .andExpect(jsonPath("$.data[1].id").value(fileId))
                .andExpect(jsonPath("$.data[1].storageKey").doesNotExist());
        mvc.perform(get("/api/files/{id}/download", fileId).session(student))
                .andExpect(status().isOk()).andExpect(content().bytes(bytes))
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("Content-Disposition", startsWith("attachment;")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void downloadsPermittedFormatsWithoutChangingOfficePackages() throws Exception {
        MockHttpSession teacher = sessionOf("class.teacher");
        long owner = id("class.teacher");
        try (var word = new XWPFDocument(); var output = new ByteArrayOutputStream()) {
            word.createParagraph().createRun().setText("测试材料");
            word.write(output);
            roundTrip(teacher, owner, "材料.docx", output.toByteArray());
        }
        roundTrip(teacher, owner, "表格.xlsx", workbook());
        roundTrip(teacher, owner, "照片.jpg", image("jpeg"));
        // 构造带交叉引用表的 PDF，偏移量按 ASCII 字节计算。
        String body = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n";
        int pages = body.length();
        body += "2 0 obj\n<< /Type /Pages /Count 0 /Kids [] >>\nendobj\n";
        String pdf = body + "xref\n0 3\n0000000000 65535 f \n0000000009 00000 n \n"
                + "%010d 00000 n \n".formatted(pages)
                + "trailer\n<< /Size 3 /Root 1 0 R >>\nstartxref\n" + body.length() + "\n%%EOF\n";
        roundTrip(teacher, owner, "资料.pdf", pdf.getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void rejectsInvalidNamesContentAndSizeWithoutLeavingFiles() throws Exception {
        MockHttpSession session = sessionOf("student.one");
        long owner = id("student.one");
        byte[] png = image("png");
        mvc.perform(multipart("/api/files").param("userId", String.valueOf(owner)).session(session))
                .andExpect(status().isBadRequest());
        for (String name : List.of("目录/图片.png", "无后缀", "图片.txt", "照片.jpeg", "表格.xlsx", "文件.pdf")) {
            mvc.perform(part(session, owner, name, png)).andExpect(status().isBadRequest());
        }
        mvc.perform(part(session, owner, "空文件.pdf", new byte[0])).andExpect(status().isBadRequest());
        mvc.perform(part(session, owner, "改名.docx", workbook())).andExpect(status().isBadRequest());
        mvc.perform(part(session, owner, "超限.png", new byte[10 * 1024 * 1024 + 1]))
                .andExpect(status().isPayloadTooLarge());
        assertNoUpload();
    }

    @Test
    void rechecksOwnerScopeEvenForOriginalUploader() throws Exception {
        long student = id("student.one");
        MockHttpSession college = sessionOf("college.admin");
        long fileId = upload(college, student, "资料.png", image("png"));
        forbidden(sessionOf("class.teacher"), student, fileId);
        MockHttpSession school = sessionOf("school.admin");
        long schoolId = id("school.admin");
        long other = upload(changedAdmin(), schoolId, "校方资料.png", image("png"));
        forbidden(sessionOf("student.one"), schoolId, other);
        forbidden(college, schoolId, other);

        // 资料随用户当前归属授权。换院后原上传人无权访问，本校管理员和本人仍能下载。
        jdbc.update("""
                INSERT INTO sys_org(id, parent_id, org_type, org_code, org_name)
                VALUES (5, 2, 'COLLEGE', 'C02', '第二学院')
                """);
        jdbc.update("UPDATE sys_org SET parent_id=5 WHERE id=4");
        forbidden(college, student, fileId);
        mvc.perform(get("/api/files/{id}/download", fileId).session(school)).andExpect(status().isOk());
        mvc.perform(get("/api/files/{id}/download", fileId).session(sessionOf("student.one")))
                .andExpect(status().isOk());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM sys_file", Integer.class));
    }

    @Test
    void schoolAdminCannotCombineTwoSchoolGrants() throws Exception {
        long student = id("student.one");
        long admin = id("school.admin");
        MockHttpSession school = sessionOf("school.admin");
        long fileId = upload(school, student, "学籍.png", image("png"));
        jdbc.update("""
                INSERT INTO sys_org(id, parent_id, org_type, org_code, org_name)
                VALUES (5, 1, 'SCHOOL', 'S02', '第二学校')
                """);
        jdbc.update("INSERT INTO sys_user_role(user_id, role_id, scope_org_id) VALUES (?, 2, 5)", admin);
        Long grant = jdbc.queryForObject(
                "SELECT id FROM sys_user_role WHERE user_id=? AND scope_org_id=5", Long.class, admin);
        mvc.perform(put("/api/auth/grant").session(school).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantId\":" + grant + "}"))
                .andExpect(status().isOk());
        // 同一人切到另一所学校后，原授权和上传者身份都不能继续作为下载依据。
        forbidden(school, student, fileId);
    }

    @Test
    void missingDamagedOrUnrelatedAttachmentDoesNotReturnBytes() throws Exception {
        MockHttpSession session = sessionOf("student.one");
        long fileId = upload(session, id("student.one"), "附件.png", image("png"));
        Path path = root.resolve(jdbc.queryForObject("SELECT storage_key FROM sys_file WHERE id=?",
                String.class, fileId));
        jdbc.update("UPDATE sys_file SET biz_type='OTHER' WHERE id=?", fileId);
        mvc.perform(get("/api/files/{id}/download", fileId).session(session)).andExpect(status().isNotFound());
        jdbc.update("UPDATE sys_file SET biz_type='USER' WHERE id=?", fileId);
        Files.write(path, new byte[]{1, 2, 3});
        mvc.perform(get("/api/files/{id}/download", fileId).session(session))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value(503));
        Files.delete(path);
        mvc.perform(get("/api/files/{id}/download", fileId).session(session))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("附件不存在"));
    }

    @Test
    void rollbackAfterServiceReturnsRemovesMetadataAuditAndDiskFile() throws Exception {
        var request = mvc.perform(get("/api/auth/me").session(sessionOf("student.one"))).andReturn().getRequest();
        Access actor = (Access) request.getAttribute(Access.ATTRIBUTE);
        var file = new MockMultipartFile("file", "附件.png", "image/png", image("png"));
        // 强制外层事务在上传方法成功返回后再回滚，验证清理不只依赖方法体内的 catch。
        transactions.executeWithoutResult(status -> {
            service.upload(actor, actor.userId(), file);
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM sys_file", Integer.class));
            status.setRollbackOnly();
        });
        assertNoUpload();
    }

    private void assertNoUpload() throws IOException {
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_file", Integer.class));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log WHERE action='FILE_UPLOADED'", Integer.class));
        try (var files = Files.list(root)) {
            assertTrue(files.findAny().isEmpty());
        }
    }

    private void forbidden(MockHttpSession session, long userId, long fileId) throws Exception {
        mvc.perform(get("/api/files?userId={id}", userId).session(session)).andExpect(status().isForbidden());
        mvc.perform(part(session, userId, "资料.png", image("png"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/{id}/download", fileId).session(session))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
    }

    private void roundTrip(MockHttpSession session, long owner, String name, byte[] bytes) throws Exception {
        long fileId = upload(session, owner, name, bytes);
        mvc.perform(get("/api/files/{id}/download", fileId).session(session))
                .andExpect(status().isOk()).andExpect(content().bytes(bytes));
    }

    private long upload(MockHttpSession session, long owner, String name, byte[] bytes) throws Exception {
        var response = mvc.perform(part(session, owner, name, bytes))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.originalName").value(name))
                .andExpect(jsonPath("$.data.fileSize").value(bytes.length))
                .andExpect(jsonPath("$.data.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.data.storageKey").doesNotExist()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data").path("id").asLong();
    }

    private MockHttpServletRequestBuilder part(MockHttpSession session, long owner, String name, byte[] bytes) {
        // 不提供具体 MIME，确保实际类型取决于服务端校验。
        return multipart("/api/files").file(new MockMultipartFile("file", name, "application/octet-stream", bytes))
                .param("userId", String.valueOf(owner)).session(session);
    }

    private byte[] image(String format) throws IOException {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, output);
        return output.toByteArray();
    }

    private byte[] workbook() throws IOException {
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            book.createSheet("测试表");
            book.write(output);
            return output.toByteArray();
        }
    }
}
