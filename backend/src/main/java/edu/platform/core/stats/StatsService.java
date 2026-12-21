package edu.platform.core.stats;

import edu.platform.core.auth.Access;
import edu.platform.core.org.OrgScope;
import edu.platform.core.stats.StatsMapper.Monthly;
import edu.platform.core.stats.StatsMapper.NameValue;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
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
class StatsService {
    record PracticeStats(long projectTotal, long published, long archived, long resultCount,
                         long coveredStudents, long studentCount, BigDecimal practiceHours,
                         BigDecimal externalHours, BigDecimal totalHours, BigDecimal avgHours,
                         BigDecimal participationRate) {}
    record CourseStats(long courseTotal, long openCount, long enrollCount, long startedCount,
                       long completedCount, long examCount, long publishedExamCount, long passedCount,
                       BigDecimal passRate, BigDecimal avgScore, BigDecimal courseHours, long certificates) {}
    record Overview(PracticeStats practice, CourseStats course,
                    List<NameValue> collegeRanking, List<Monthly> monthly) {}

    private final StatsMapper mapper;
    private final OrgScope scope;

    StatsService(StatsMapper mapper, OrgScope scope) {
        this.mapper = mapper;
        this.scope = scope;
    }

    Overview overview(Access actor, Long orgId) {
        List<Long> ids = scopedIds(actor, orgId);
        var projects = mapper.projectCounts(ids);
        var awards = mapper.awardStats(ids);
        var external = mapper.externalHours(ids);
        if (external == null) external = BigDecimal.ZERO;
        long students = mapper.studentCount(ids);
        BigDecimal practiceHours = awards.resultHours() == null ? BigDecimal.ZERO : awards.resultHours();
        BigDecimal totalHours = practiceHours.add(external);
        BigDecimal avg = students == 0 ? BigDecimal.ZERO
                : totalHours.divide(BigDecimal.valueOf(students), 2, RoundingMode.HALF_UP);
        BigDecimal rate = students == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(awards.coveredStudents() * 100L)
                        .divide(BigDecimal.valueOf(students), 2, RoundingMode.HALF_UP);
        var practice = new PracticeStats(projects.projectTotal(), projects.published(), projects.archived(),
                awards.resultCount(), awards.coveredStudents(), students, scale(practiceHours), scale(external),
                scale(totalHours), avg, rate);

        var courses = mapper.courseCounts(ids);
        var enroll = mapper.enrollStats(ids);
        var courseAwards = mapper.courseAwardStats(ids);
        var attempts = mapper.attemptStats(ids);
        BigDecimal passRate = attempts.publishedCount() == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(attempts.passedCount() * 100L)
                        .divide(BigDecimal.valueOf(attempts.publishedCount()), 2, RoundingMode.HALF_UP);
        BigDecimal avgScore = attempts.avgScore() == null ? BigDecimal.ZERO
                : attempts.avgScore().setScale(2, RoundingMode.HALF_UP);
        BigDecimal courseHours = courseAwards.courseHours() == null ? BigDecimal.ZERO : courseAwards.courseHours();
        var course = new CourseStats(courses.total(), courses.openCount(), enroll.enrollCount(),
                enroll.startedCount(), courseAwards.certificates(), attempts.examCount(), attempts.publishedCount(),
                attempts.passedCount(), passRate, avgScore, scale(courseHours), courseAwards.certificates());

        List<Monthly> monthly = new ArrayList<>(mapper.monthly(ids));
        Collections.reverse(monthly);
        return new Overview(practice, course, mapper.collegeRanking(ids), monthly);
    }

    byte[] export(Access actor, Long orgId) {
        Overview data = overview(actor, orgId);
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet practice = workbook.createSheet("公益实践统计");
            String[][] practiceRows = {
                    {"项目总数", String.valueOf(data.practice().projectTotal())},
                    {"实施中项目", String.valueOf(data.practice().published())},
                    {"已归档项目", String.valueOf(data.practice().archived())},
                    {"成果总数", String.valueOf(data.practice().resultCount())},
                    {"覆盖学生人数", String.valueOf(data.practice().coveredStudents())},
                    {"在校学生人数", String.valueOf(data.practice().studentCount())},
                    {"学生参与率(%)", data.practice().participationRate().toPlainString()},
                    {"实践发放时长", data.practice().practiceHours().toPlainString()},
                    {"第三方导入时长", data.practice().externalHours().toPlainString()},
                    {"公益时长合计", data.practice().totalHours().toPlainString()},
                    {"人均公益时长", data.practice().avgHours().toPlainString()},
                    {"公益证书数", String.valueOf(data.practice().resultCount())},
            };
            fillTwoColumn(practice, "指标", "数值", practiceRows);

            Sheet ranking = workbook.createSheet("学院公益时长排名");
            Row rankHeader = ranking.createRow(0);
            rankHeader.createCell(0).setCellValue("学院");
            rankHeader.createCell(1).setCellValue("公益时长");
            int rowNo = 1;
            for (NameValue item : data.collegeRanking()) {
                Row row = ranking.createRow(rowNo++);
                row.createCell(0).setCellValue(item.name());
                row.createCell(1).setCellValue(item.value() == null ? 0 : item.value().doubleValue());
            }
            ranking.setColumnWidth(0, 6000);

            Sheet monthly = workbook.createSheet("月度公益时长");
            Row monthHeader = monthly.createRow(0);
            monthHeader.createCell(0).setCellValue("月份");
            monthHeader.createCell(1).setCellValue("公益时长");
            monthHeader.createCell(2).setCellValue("发放成果数");
            rowNo = 1;
            for (Monthly item : data.monthly()) {
                Row row = monthly.createRow(rowNo++);
                row.createCell(0).setCellValue(item.month());
                row.createCell(1).setCellValue(item.value() == null ? 0 : item.value().doubleValue());
                row.createCell(2).setCellValue(item.count());
            }
            monthly.setColumnWidth(0, 4000);

            Sheet course = workbook.createSheet("在线课程统计");
            String[][] courseRows = {
                    {"课程总数", String.valueOf(data.course().courseTotal())},
                    {"已开放课程", String.valueOf(data.course().openCount())},
                    {"选课人数", String.valueOf(data.course().enrollCount())},
                    {"开始学习人数", String.valueOf(data.course().startedCount())},
                    {"完成人数", String.valueOf(data.course().completedCount())},
                    {"考试人次", String.valueOf(data.course().examCount())},
                    {"已发布成绩人次", String.valueOf(data.course().publishedExamCount())},
                    {"考试通过率(%)", data.course().passRate().toPlainString()},
                    {"考试平均成绩", data.course().avgScore().toPlainString()},
                    {"课程发放时长", data.course().courseHours().toPlainString()},
                    {"课程证书数", String.valueOf(data.course().certificates())},
            };
            fillTwoColumn(course, "指标", "数值", courseRows);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "统计报表导出失败");
        }
    }

    private static void fillTwoColumn(Sheet sheet, String first, String second, String[][] rows) {
        Row header = sheet.createRow(0);
        header.createCell(0).setCellValue(first);
        header.createCell(1).setCellValue(second);
        int index = 1;
        for (String[] pair : rows) {
            Row row = sheet.createRow(index++);
            row.createCell(0).setCellValue(pair[0]);
            row.createCell(1).setCellValue(pair[1]);
        }
        sheet.setColumnWidth(0, 6000);
        sheet.setColumnWidth(1, 4200);
    }

    private List<Long> scopedIds(Access actor, Long orgId) {
        if ("STUDENT".equals(actor.roleCode())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅教师和管理员可查看统计分析");
        }
        if (orgId == null) return scope.ids(actor);
        scope.requireVisible(actor, orgId);
        return scope.idsUnder(actor, orgId);
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}