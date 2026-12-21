package edu.platform.core.archive;

import edu.platform.core.archive.ArchiveMapper.CourseRecord;
import edu.platform.core.archive.ArchiveMapper.ExternalRecord;
import edu.platform.core.archive.ArchiveMapper.PracticeRecord;
import edu.platform.core.archive.ArchiveMapper.Profile;
import edu.platform.core.archive.ArchiveMapper.StudentRow;
import edu.platform.core.auth.Access;
import edu.platform.core.org.OrgScope;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
class ArchiveService {
    record StudentView(long id, String realName, String studentNo, String schoolStatus, long orgId,
                       String className, String collegeName, String schoolName,
                       BigDecimal practiceHours, BigDecimal externalHours, BigDecimal courseHours,
                       BigDecimal totalHours, long practiceCount, long courseCount) {}
    record Page(long total, List<StudentView> records) {}
    record Summary(BigDecimal practiceHours, BigDecimal externalHours, BigDecimal courseHours,
                   BigDecimal totalHours, long practiceCount, long courseCount, long certificateCount) {}
    record Detail(Profile student, Summary summary, List<PracticeRecord> practiceRecords,
                  List<ExternalRecord> externalRecords, List<CourseRecord> courseRecords) {}

    private final ArchiveMapper mapper;
    private final OrgScope scope;

    ArchiveService(ArchiveMapper mapper, OrgScope scope) {
        this.mapper = mapper;
        this.scope = scope;
    }

    Detail me(Access actor) {
        if (!"STUDENT".equals(actor.roleCode())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅学生可查看本人公益档案");
        }
        return detail(actor, actor.userId());
    }

    Page page(Access actor, int page, int size, Long orgId, String keyword) {
        requireStaff(actor);
        if (page < 1 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码须从 1 开始，每页数量为 1 至 100");
        }
        List<Long> orgIds = scopedOrgIds(actor, orgId);
        String key = keyword == null ? "" : keyword.strip();
        long total = mapper.countStudents(orgIds, key);
        long offset = (page - 1L) * size;
        List<StudentView> rows = offset >= total ? List.of()
                : mapper.students(orgIds, key, offset, size).stream().map(this::view).toList();
        return new Page(total, rows);
    }

    Detail detail(Access actor, long studentId) {
        Profile profile = mapper.profile(studentId);
        if (profile == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "学生档案不存在");
        boolean student = "STUDENT".equals(actor.roleCode());
        if (student) {
            if (actor.userId() != studentId) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只能查看本人公益档案");
            }
        } else if (!scope.ids(actor).contains(profile.orgId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "该学生不在当前授权范围内");
        }
        var practice = mapper.practiceRecords(studentId);
        var external = mapper.externalRecords(studentId);
        var course = mapper.courseRecords(studentId);
        BigDecimal practiceHours = practice.stream().map(PracticeRecord::hours)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal externalHours = external.stream().map(ExternalRecord::hours)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal courseHours = course.stream().filter(r -> r.revokedAt() == null)
                .map(CourseRecord::hours).reduce(BigDecimal.ZERO, BigDecimal::add);
        long validCourse = course.stream().filter(r -> r.revokedAt() == null).count();
        Summary summary = new Summary(scale(practiceHours), scale(externalHours), scale(courseHours),
                scale(practiceHours.add(externalHours).add(courseHours)),
                practice.size(), validCourse, practice.size() + validCourse);
        return new Detail(profile, summary, practice, external, course);
    }

    byte[] export(Access actor, Long orgId, String keyword) {
        requireStaff(actor);
        List<Long> orgIds = scopedOrgIds(actor, orgId);
        String key = keyword == null ? "" : keyword.strip();
        List<StudentView> rows = mapper.students(orgIds, key, 0, 5000).stream().map(this::view).toList();
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("学生公益档案");
            String[] headers = {"学校", "学院", "班级", "姓名", "学号", "学籍状态", "实践时长", "第三方时长",
                    "课程时长", "合计时长", "实践成果数", "课程证书数"};
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            int index = 1;
            for (StudentView row : rows) {
                Row line = sheet.createRow(index++);
                line.createCell(0).setCellValue(row.schoolName());
                line.createCell(1).setCellValue(row.collegeName());
                line.createCell(2).setCellValue(row.className());
                line.createCell(3).setCellValue(row.realName());
                line.createCell(4).setCellValue(row.studentNo() == null ? "" : row.studentNo());
                line.createCell(5).setCellValue("IN_SCHOOL".equals(row.schoolStatus()) ? "在校" : "离校");
                line.createCell(6).setCellValue(row.practiceHours().doubleValue());
                line.createCell(7).setCellValue(row.externalHours().doubleValue());
                line.createCell(8).setCellValue(row.courseHours().doubleValue());
                line.createCell(9).setCellValue(row.totalHours().doubleValue());
                line.createCell(10).setCellValue(row.practiceCount());
                line.createCell(11).setCellValue(row.courseCount());
            }
            for (int i = 0; i < headers.length; i++) sheet.setColumnWidth(i, i < 3 ? 5000 : 3600);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "档案导出失败");
        }
    }

    private StudentView view(StudentRow row) {
        BigDecimal total = row.practiceHours().add(row.externalHours()).add(row.courseHours());
        return new StudentView(row.id(), row.realName(), row.studentNo(), row.schoolStatus(), row.orgId(),
                row.className(), row.collegeName(), row.schoolName(), scale(row.practiceHours()),
                scale(row.externalHours()), scale(row.courseHours()), scale(total),
                row.practiceCount(), row.courseCount());
    }

    private void requireStaff(Access actor) {
        if ("STUDENT".equals(actor.roleCode())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅教师和管理员可查询学生档案");
        }
    }

    private List<Long> scopedOrgIds(Access actor, Long orgId) {
        if (orgId == null) return scope.ids(actor);
        scope.requireVisible(actor, orgId);
        return scope.idsUnder(actor, orgId);
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}