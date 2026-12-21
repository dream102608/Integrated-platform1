package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.file.FileInfo;
import edu.platform.core.file.UserFileService;
import edu.platform.core.org.OrgScope;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.io.ByteArrayOutputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class PracticeImportService {
    record BatchView(PracticeImportMapper.Batch batch, List<PracticeImportMapper.ImportRow> rows) {}
    record ImportResult(long batchId, long fileId, int total, int imported, int failed, int duplicates) {}
    private record Line(int rowNo, String studentNo, String source, String key, String name,
                        BigDecimal hours, LocalDateTime completedAt, String error) {}

    private static final int MAX_ROWS = 2000;
    private static final DateTimeFormatter DATE_MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final PracticeImportMapper mapper;
    private final OrgScope orgScope;
    private final UserFileService files;

    PracticeImportService(PracticeImportMapper mapper, OrgScope orgScope, UserFileService files) {
        this.mapper = mapper;
        this.orgScope = orgScope;
        this.files = files;
    }

    @Transactional(readOnly = true)
    List<PracticeImportMapper.Batch> batches(Access actor) {
        orgScope.requireAdmin(actor);
        return mapper.batches(orgScope.ids(actor));
    }

    @Transactional(readOnly = true)
    BatchView batch(Access actor, long id) {
        orgScope.requireAdmin(actor);
        var visible = orgScope.ids(actor);
        var entry = mapper.batch(id, visible);
        if (entry == null) throw missing();
        return new BatchView(entry, mapper.rows(id));
    }

    @Transactional(readOnly = true)
    List<PracticeImportMapper.ExternalHour> externalHours(Access actor) {
        Long self = null;
        List<Long> orgIds;
        if ("STUDENT".equals(actor.roleCode())) {
            self = actor.userId();
            orgIds = List.of(actor.orgId());
        } else {
            orgScope.requireAdmin(actor);
            orgIds = orgScope.ids(actor);
        }
        return mapper.externalHours(self, orgIds);
    }

    ImportResult importFile(Access actor, long scopeOrgId, MultipartFile file) {
        orgScope.requireAdmin(actor);
        List<Long> visible = orgScope.ids(actor);
        if (!visible.contains(scopeOrgId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "导入组织不在当前授权范围内");
        List<Long> importOrgIds = orgScope.idsUnder(actor, scopeOrgId);
        if (file == null || file.isEmpty() || file.getSize() > 10L * 1024 * 1024) throw bad("请上传不超过 10 MB 的 XLSX 文件");
        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.length() > 255 || !fileName.toLowerCase().endsWith(".xlsx")) {
            throw bad("文件名无效，请选择 XLSX 格式模板");
        }
        List<Line> lines = parse(file);
        mapper.createBatch(actor.userId(), scopeOrgId, fileName);
        long batchId = mapper.insertedBatchId();
        FileInfo stored = files.uploadForBusiness(actor, "PRACTICE_IMPORT", batchId, file);
        int imported = 0;
        int failed = 0;
        int duplicates = 0;
        for (Line line : lines) {
            String error = line.error();
            Long studentId = null;
            String status = "FAILED";
            if (error == null) {
                List<PracticeImportMapper.Student> matches = mapper.students(line.studentNo(), importOrgIds);
                if (matches.isEmpty()) error = "未找到当前授权范围内的在校学生";
                else if (matches.size() > 1) error = "该学号在当前范围内不唯一，请缩小导入范围";
                else {
                    var student = matches.get(0);
                    studentId = student.id();
                    int created = mapper.insertExternal(batchId, student.id(), student.orgId(), line.source(), line.key(), line.name(),
                            line.hours(), line.completedAt(), actor.userId());
                    if (created == 1) {
                        status = "IMPORTED";
                        imported++;
                    } else {
                        status = "DUPLICATE";
                        error = "来源和记录编号已导入过";
                        duplicates++;
                    }
                }
            }
            if ("FAILED".equals(status)) failed++;
            mapper.insertRow(batchId, line.rowNo(), studentId, line.source(), line.key(), line.name(), line.hours(), status, error);
        }
        int failedTotal = failed + duplicates;
        mapper.finishBatch(batchId, stored.id(), lines.size(), imported, failedTotal);
        mapper.audit(actor.userId(), batchId, scopeOrgId);
        return new ImportResult(batchId, stored.id(), lines.size(), imported, failed, duplicates);
    }

    byte[] template(Access actor) {
        orgScope.requireAdmin(actor);
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("实践时长导入");
            var header = sheet.createRow(0);
            sheet.createRow(1);
            String[] columns = {"学号", "来源", "记录编号", "活动名称", "时长(小时)", "完成时间"};
            for (int i = 0; i < columns.length; i++) {
                header.createCell(i).setCellValue(columns[i]);
                sheet.setColumnWidth(i, i == 3 ? 7000 : 4800);
            }
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "模板生成失败");
        }
    }

    private List<Line> parse(MultipartFile file) {
        try (var input = file.getInputStream(); var workbook = WorkbookFactory.create(input)) {
            var sheet = workbook.getNumberOfSheets() == 0 ? null : workbook.getSheetAt(0);
            if (sheet == null || sheet.getPhysicalNumberOfRows() < 2) throw bad("模板至少需要一行表头和一行数据");
            if (sheet.getLastRowNum() > MAX_ROWS) throw bad("单次最多导入 2000 行数据");
            var formatter = new DataFormatter();
            var header = sheet.getRow(sheet.getFirstRowNum());
            String[] names = {"学号", "来源", "记录编号", "活动名称", "时长(小时)", "完成时间"};
            for (int i = 0; i < names.length; i++) {
                if (!names[i].equals(cellText(header == null ? null : header.getCell(i), formatter))) {
                    throw bad("模板表头不正确，列顺序应为：学号、来源、记录编号、活动名称、时长(小时)、完成时间");
                }
            }
            var rows = new ArrayList<Line>();
            for (int index = sheet.getFirstRowNum() + 1; index <= sheet.getLastRowNum(); index++) {
                var row = sheet.getRow(index);
                if (row == null || blank(row, formatter)) continue;
                if (rows.size() >= MAX_ROWS) throw bad("单次最多导入 2000 行数据");
                try {
                    rejectFormula(row);
                    String studentNo = text(row.getCell(0), formatter, 64, "学号");
                    String source = text(row.getCell(1), formatter, 80, "来源");
                    String key = text(row.getCell(2), formatter, 120, "记录编号");
                    String name = text(row.getCell(3), formatter, 200, "活动名称");
                    BigDecimal hours = new BigDecimal(text(row.getCell(4), formatter, 20, "时长"));
                    if (hours.scale() > 2 || hours.signum() <= 0 || hours.compareTo(new BigDecimal("9999.99")) > 0) {
                        throw bad("时长须大于 0 且最多保留两位小数");
                    }
                    LocalDateTime completedAt = date(row.getCell(5), formatter);
                    rows.add(new Line(index + 1, studentNo, source, key, name, hours, completedAt, null));
                } catch (RuntimeException invalid) {
                    String reason = invalid instanceof ResponseStatusException status
                            ? status.getReason() : "时长或日期格式不正确";
                    rows.add(new Line(index + 1, null, null, null, null, null, null, reason));
                }
            }
            if (rows.isEmpty()) throw bad("模板中没有可导入的数据行");
            return rows;
        } catch (ResponseStatusException expected) {
            throw expected;
        } catch (IOException | org.apache.poi.openxml4j.exceptions.InvalidFormatException | RuntimeException invalid) {
            throw bad("文件不是有效的 XLSX 工作簿");
        }
    }

    private static String text(Cell cell, DataFormatter formatter, int max, String label) {
        String value = cellText(cell, formatter).strip();
        if (value.isEmpty() || value.length() > max) throw bad(label + "不能为空且不能超过 " + max + " 个字符");
        return value;
    }

    private static String cellText(Cell cell, DataFormatter formatter) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return "";
        if (cell.getCellType() == CellType.FORMULA) throw bad("模板不能包含公式");
        return formatter.formatCellValue(cell);
    }

    private static boolean blank(org.apache.poi.ss.usermodel.Row row, DataFormatter formatter) {
        for (int i = 0; i < 6; i++) {
            Cell cell = row.getCell(i);
            if (cell != null && (cell.getCellType() == CellType.FORMULA
                    || !formatter.formatCellValue(cell).isBlank())) return false;
        }
        return true;
    }

    private static void rejectFormula(org.apache.poi.ss.usermodel.Row row) {
        for (int i = 0; i < 6; i++) {
            Cell cell = row.getCell(i);
            if (cell != null && cell.getCellType() == CellType.FORMULA) throw bad("模板不能包含公式");
        }
    }

    private static LocalDateTime date(Cell cell, DataFormatter formatter) {
        if (cell == null) throw bad("完成时间不能为空");
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        }
        String value = formatter.formatCellValue(cell).strip();
        try { return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME); }
        catch (DateTimeParseException ignored) {
            try { return LocalDateTime.parse(value, DATE_MINUTE); }
            catch (DateTimeParseException alsoIgnored) {
                try { return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).atStartOfDay(); }
                catch (DateTimeParseException invalid) { throw bad("完成时间请使用 YYYY-MM-DD 或 YYYY-MM-DD HH:mm"); }
            }
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "导入批次不存在或不在当前授权范围内");
    }
}
