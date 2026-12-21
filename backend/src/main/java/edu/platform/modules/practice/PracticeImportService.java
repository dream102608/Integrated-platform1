package edu.platform.modules.practice;

import edu.platform.core.auth.Access;
import edu.platform.core.file.FileInfo;
import edu.platform.core.file.UserFileService;
import edu.platform.core.modules.ModuleAccess;
import edu.platform.core.modules.ModuleAccess.Created;
import edu.platform.core.notification.NotificationService;
import edu.platform.core.org.OrgScope;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
    record HourInput(@NotBlank @Size(max=64) String studentNo, @NotBlank @Size(max=200) String activityName,
                     @NotNull @Positive @Digits(integer=4, fraction=2) BigDecimal hours,
                     @NotNull LocalDateTime completedAt) {}
    private record Line(int rowNo, String studentNo, String source, String key, String name,
                        BigDecimal hours, LocalDateTime completedAt, String error) {}

    private static final int MAX_ROWS = 2000;
    private static final DateTimeFormatter DATE_MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String[] EXTERNAL_COLUMNS = {"学号", "来源", "记录编号", "活动名称", "时长(小时)", "完成时间"};
    private static final String[] OFFLINE_COLUMNS = {"学号", "活动名称", "时长(小时)", "完成时间"};
    private final PracticeImportMapper mapper;
    private final PracticeExtMapper ext;
    private final OrgScope orgScope;
    private final UserFileService files;
    private final NotificationService notifications;

    PracticeImportService(PracticeImportMapper mapper, PracticeExtMapper ext, OrgScope orgScope,
                          UserFileService files, NotificationService notifications) {
        this.mapper = mapper;
        this.ext = ext;
        this.orgScope = orgScope;
        this.files = files;
        this.notifications = notifications;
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

    ImportResult importFile(Access actor, long scopeOrgId, MultipartFile file, String type, boolean overwrite) {
        orgScope.requireAdmin(actor);
        String batchType = type == null || type.isBlank() ? "EXTERNAL" : type.strip().toUpperCase();
        if (!Set.of("EXTERNAL", "OFFLINE").contains(batchType)) throw bad("导入类型仅支持第三方数据或线下时长");
        boolean offline = "OFFLINE".equals(batchType);
        List<Long> visible = orgScope.ids(actor);
        if (!visible.contains(scopeOrgId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "导入组织不在当前授权范围内");
        List<Long> importOrgIds = orgScope.idsUnder(actor, scopeOrgId);
        if (file == null || file.isEmpty() || file.getSize() > 10L * 1024 * 1024) throw bad("请上传不超过 10 MB 的 XLSX 文件");
        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.length() > 255 || !fileName.toLowerCase().endsWith(".xlsx")) {
            throw bad("文件名无效，请选择 XLSX 格式模板");
        }
        List<Line> lines = parse(file, offline);
        mapper.createBatch(actor.userId(), scopeOrgId, fileName, batchType);
        long batchId = mapper.insertedBatchId();
        FileInfo stored = files.uploadForBusiness(actor, "PRACTICE_IMPORT", batchId, file);
        int imported = 0;
        int failed = 0;
        int duplicates = 0;
        for (Line line : lines) {
            String error = line.error();
            String rowError = error;
            Long studentId = null;
            String status = "FAILED";
            if (error == null) {
                List<PracticeImportMapper.Student> matches = mapper.students(line.studentNo(), importOrgIds);
                if (matches.isEmpty()) {
                    error = "未找到当前授权范围内的在校学生";
                    rowError = error;
                } else if (matches.size() > 1) {
                    error = "该学号在当前范围内不唯一，请缩小导入范围";
                    rowError = error;
                } else {
                    var student = matches.get(0);
                    studentId = student.id();
                    Long duplicate = ext.duplicateHour(student.id(), line.name(), line.completedAt());
                    if (duplicate != null) {
                        if (overwrite) {
                            ext.overwriteHour(duplicate, line.hours(), offline ? "PENDING" : "APPROVED");
                            status = "IMPORTED";
                            imported++;
                            rowError = "已覆盖原有记录";
                        } else {
                            status = "DUPLICATE";
                            error = "学号、活动名称和完成时间相同的记录已存在";
                            rowError = error;
                            duplicates++;
                        }
                    } else {
                        String key = line.key() == null ? "B" + batchId + "-" + line.rowNo() : line.key();
                        int created = mapper.insertExternal(batchId, student.id(), student.orgId(), line.source(), key,
                                offline ? "OFFLINE" : "EXTERNAL", line.name(), line.hours(), line.completedAt(),
                                actor.userId(), offline ? "PENDING" : "APPROVED");
                        if (created == 1) {
                            status = "IMPORTED";
                            imported++;
                        } else {
                            status = "DUPLICATE";
                            error = "来源和记录编号已导入过";
                            rowError = error;
                            duplicates++;
                        }
                    }
                }
            }
            if ("FAILED".equals(status)) failed++;
            mapper.insertRow(batchId, line.rowNo(), studentId, line.source(), line.key(), line.name(), line.hours(), status, rowError);
        }
        int failedTotal = failed + duplicates;
        mapper.finishBatch(batchId, stored.id(), lines.size(), imported, failedTotal);
        mapper.audit(actor.userId(), batchId, scopeOrgId);
        return new ImportResult(batchId, stored.id(), lines.size(), imported, failed, duplicates);
    }

    byte[] template(Access actor) {
        orgScope.requireAdmin(actor);
        return workbook("实践时长导入", EXTERNAL_COLUMNS);
    }

    /** 线下时长录入模板：学号、活动名称、时长(小时)、完成时间。导入后进入待审核。 */
    byte[] offlineTemplate(Access actor) {
        orgScope.requireAdmin(actor);
        return workbook("线下实践时长", OFFLINE_COLUMNS);
    }

    private byte[] workbook(String sheetName, String[] columns) {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet(sheetName);
            var header = sheet.createRow(0);
            sheet.createRow(1);
            for (int i = 0; i < columns.length; i++) {
                header.createCell(i).setCellValue(columns[i]);
                sheet.setColumnWidth(i, i == columns.length - 2 ? 7000 : 4800);
            }
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "模板生成失败");
        }
    }

    private List<Line> parse(MultipartFile file, boolean offline) {
        try (var input = file.getInputStream(); var workbook = WorkbookFactory.create(input)) {
            var sheet = workbook.getNumberOfSheets() == 0 ? null : workbook.getSheetAt(0);
            if (sheet == null || sheet.getPhysicalNumberOfRows() < 2) throw bad("模板至少需要一行表头和一行数据");
            if (sheet.getLastRowNum() > MAX_ROWS) throw bad("单次最多导入 2000 行数据");
            var formatter = new DataFormatter();
            var header = sheet.getRow(sheet.getFirstRowNum());
            String[] names = offline ? OFFLINE_COLUMNS : EXTERNAL_COLUMNS;
            for (int i = 0; i < names.length; i++) {
                if (!names[i].equals(cellText(header == null ? null : header.getCell(i), formatter))) {
                    throw bad(offline
                            ? "模板表头不正确，列顺序应为：学号、活动名称、时长(小时)、完成时间"
                            : "模板表头不正确，列顺序应为：学号、来源、记录编号、活动名称、时长(小时)、完成时间");
                }
            }
            var rows = new ArrayList<Line>();
            for (int index = sheet.getFirstRowNum() + 1; index <= sheet.getLastRowNum(); index++) {
                var row = sheet.getRow(index);
                if (row == null || blank(row, formatter, names.length)) continue;
                if (rows.size() >= MAX_ROWS) throw bad("单次最多导入 2000 行数据");
                try {
                    rejectFormula(row, names.length);
                    if (offline) {
                        String studentNo = text(row.getCell(0), formatter, 64, "学号");
                        String name = text(row.getCell(1), formatter, 200, "活动名称");
                        BigDecimal hours = hours(row.getCell(2), formatter);
                        LocalDateTime completedAt = date(row.getCell(3), formatter);
                        rows.add(new Line(index + 1, studentNo, "OFFLINE", null, name, hours, completedAt, null));
                    } else {
                        String studentNo = text(row.getCell(0), formatter, 64, "学号");
                        String source = text(row.getCell(1), formatter, 80, "来源");
                        String key = text(row.getCell(2), formatter, 120, "记录编号");
                        String name = text(row.getCell(3), formatter, 200, "活动名称");
                        BigDecimal hours = hours(row.getCell(4), formatter);
                        LocalDateTime completedAt = date(row.getCell(5), formatter);
                        rows.add(new Line(index + 1, studentNo, source, key, name, hours, completedAt, null));
                    }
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
        } catch (IOException | RuntimeException invalid) {
            throw bad("文件不是有效的 XLSX 工作簿");
        }
    }

    private static BigDecimal hours(Cell cell, DataFormatter formatter) {
        BigDecimal hours = new BigDecimal(text(cell, formatter, 20, "时长"));
        if (hours.scale() > 2 || hours.signum() <= 0 || hours.compareTo(new BigDecimal("9999.99")) > 0) {
            throw bad("时长须大于 0 且最多保留两位小数");
        }
        return hours;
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

    private static boolean blank(org.apache.poi.ss.usermodel.Row row, DataFormatter formatter, int columns) {
        for (int i = 0; i < columns; i++) {
            Cell cell = row.getCell(i);
            if (cell != null && (cell.getCellType() == CellType.FORMULA
                    || !formatter.formatCellValue(cell).isBlank())) return false;
        }
        return true;
    }

    private static void rejectFormula(org.apache.poi.ss.usermodel.Row row, int columns) {
        for (int i = 0; i < columns; i++) {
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

    // ---------- 线下公益时长：单条录入、独立审核、批次撤回 ----------

    @Transactional(readOnly = true)
    List<PracticeExtMapper.HourRecord> hourRecords(Access actor, String status, String keyword) {
        orgScope.requireAdmin(actor);
        String filter = status == null || status.isBlank() ? null : status.strip().toUpperCase();
        if (filter != null && !Set.of("PENDING", "APPROVED", "REJECTED").contains(filter)) {
            throw bad("审核状态无效");
        }
        String query = keyword == null || keyword.isBlank() ? null : keyword.strip();
        return ext.hourRecords(orgScope.ids(actor), filter, query);
    }

    Created createHourRecord(Access actor, HourInput input) {
        orgScope.requireAdmin(actor);
        if (input.completedAt().isAfter(LocalDateTime.now())) throw bad("完成时间不能晚于当前时间");
        String studentNo = input.studentNo().strip();
        String activityName = input.activityName().strip();
        var matches = mapper.students(studentNo, orgScope.ids(actor));
        if (matches.isEmpty()) throw bad("未找到当前授权范围内的在校学生");
        if (matches.size() > 1) throw bad("该学号在当前范围内不唯一，请缩小范围");
        var student = matches.get(0);
        if (ext.duplicateHour(student.id(), activityName, input.completedAt()) != null) {
            throw bad("该学生已存在同活动名称、同完成时间的记录，无需重复录入");
        }
        mapper.createBatch(actor.userId(), actor.orgId(), "单条线下时长录入", "OFFLINE");
        long batchId = mapper.insertedBatchId();
        mapper.insertExternal(batchId, student.id(), student.orgId(), "OFFLINE", "S-" + batchId, "OFFLINE",
                activityName, input.hours(), input.completedAt(), actor.userId(), "PENDING");
        long id = ext.insertedId();
        mapper.updateBatchCounts(batchId, 1, 1, 0);
        ext.audit(actor.userId(), "PRACTICE_HOURS_SUBMITTED", id, student.orgId());
        return new Created(id);
    }

    void reviewHour(Access actor, long id, ModuleAccess.Decision decision) {
        orgScope.requireAdmin(actor);
        var target = ModuleAccess.required(ext.hourTarget(id));
        if (!orgScope.ids(actor).contains(target.studentOrgId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在或不在当前授权范围内");
        }
        ModuleAccess.check("PENDING".equals(target.approvalStatus()) && "ACTIVE".equals(target.status()),
                "该记录不在待审核状态");
        String status = decision.approved() ? "APPROVED" : "REJECTED";
        ModuleAccess.check(ext.reviewHour(id, status, actor.userId(), decision.comment()) == 1,
                "记录状态已变化，请刷新");
        ext.audit(actor.userId(), "PRACTICE_HOURS_" + status, id, target.studentOrgId());
        String outcome = decision.approved() ? "线下公益时长已审核通过" : "线下公益时长未通过";
        String detail = decision.approved()
                ? target.activityName() + "：" + target.hours() + " 小时已计入公益时长。"
                : target.activityName() + "：原因：" + decision.comment();
        notifications.send(target.studentId(), "PRACTICE", outcome, detail, "ARCHIVE", null);
    }

    int revokeBatch(Access actor, long id) {
        orgScope.requireAdmin(actor);
        var batch = mapper.batch(id, orgScope.ids(actor));
        if (batch == null) throw missing();
        ModuleAccess.check("ACTIVE".equals(batch.batchStatus()), "批次已撤回，无需重复操作");
        ModuleAccess.check(mapper.revokeBatch(id) == 1, "批次状态已变化，请刷新");
        int revoked = mapper.revokeBatchRecords(id);
        ext.audit(actor.userId(), "PRACTICE_HOURS_REVOKED", id, batch.scopeOrgId());
        return revoked;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "导入批次不存在或不在当前授权范围内");
    }
}