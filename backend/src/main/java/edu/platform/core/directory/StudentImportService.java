package edu.platform.core.directory;

import static edu.platform.core.directory.DirectoryRules.badRequest;

import edu.platform.core.auth.Access;
import edu.platform.core.auth.PasswordRules;
import edu.platform.core.org.OrgScope;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbookType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
class StudentImportService {
    private static final long MAX_BYTES = 2L * 1024 * 1024;
    private static final int MAX_ROWS = 200;
    private static final String[] HEADERS = {"用户名", "姓名", "学号", "手机号"};
    private final OrgScope scope;
    private final DirectoryService directory;

    StudentImportService(OrgScope scope, DirectoryService directory) {
        this.scope = scope;
        this.directory = directory;
    }

    /**
     * 本方法刻意不启用外层事务。经另一个 Spring Bean 调用 create，每一行都有独立事务，
     * 失败时先由事务代理回滚该行，再在此收集原因。重传文件也不会覆盖已创建的学生。
     */
    Result importStudents(Access actor, MultipartFile file, long orgId, String password) {
        scope.requireAdmin(actor);
        PasswordRules.check(password);
        List<SourceRow> rows = readWorkbook(file);
        long batchId = directory.openBatch(actor, orgId);
        List<RowError> errors = new ArrayList<>();
        for (SourceRow row : rows) {
            if (row.error() != null) {
                errors.add(new RowError(row.number(), row.error()));
                continue;
            }
            String[] cells = row.cells();
            try {
                directory.create(actor, new DirectoryController.Create(
                        cells[0], cells[1], cells[3], orgId, "STUDENT", cells[2], password));
            } catch (ResponseStatusException error) {
                // 不把数据库故障等系统错误伪装成表格问题，交给统一异常处理器。
                if (!error.getStatusCode().is4xxClientError()) {
                    throw error;
                }
                errors.add(new RowError(row.number(), error.getReason()));
            }
        }
        return new Result(batchId, rows.size() - errors.size(), errors.size(), errors);
    }

    /** 先读完首张表并关闭文件，损坏的工作簿、错误的表头或超长表格不会产生任何数据库写入。 */
    private List<SourceRow> readWorkbook(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (file.isEmpty() || file.getSize() > MAX_BYTES || name == null
                || !name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw badRequest("请上传非空且不超过 2 MB 的 .xlsx 文件");
        }
        try (InputStream input = file.getInputStream(); XSSFWorkbook workbook = new XSSFWorkbook(input)) {
            if (workbook.getWorkbookType() != XSSFWorkbookType.XLSX || workbook.getNumberOfSheets() == 0) {
                throw badRequest("请上传包含工作表的 .xlsx 文件");
            }
            Sheet sheet = workbook.getSheetAt(0);
            SourceRow header = readRow(sheet.getRow(0), 1);
            if (header.error() != null || !Arrays.equals(header.cells(), HEADERS)) {
                throw badRequest("首表首行须依次为：用户名、姓名、学号、手机号");
            }
            // 下标 0 是表头，最后一行下标正好等于待导入行数；中间的空行也保留原行号。
            int last = sheet.getLastRowNum();
            if (last < 1 || last > MAX_ROWS) {
                throw badRequest("学生数据须为 1 至 200 行");
            }
            List<SourceRow> rows = new ArrayList<>(last);
            for (int index = 1; index <= last; index++) {
                rows.add(readRow(sheet.getRow(index), index + 1));
            }
            return rows;
        } catch (ResponseStatusException invalid) {
            throw invalid;
        } catch (IOException | RuntimeException invalid) {
            // POI 对损坏、加密及伪装的文件可能抛出不同的解析异常，不将内部细节返给客户端。
            throw badRequest("无法读取工作簿，请检查 .xlsx 文件是否完整且未加密");
        }
    }

    private SourceRow readRow(Row row, int number) {
        String[] values = {"", "", "", ""};
        if (row != null) {
            for (Cell cell : row) {
                if (cell.getCellType() == CellType.BLANK) {
                    continue;
                }
                int column = cell.getColumnIndex();
                if (column >= HEADERS.length) {
                    return new SourceRow(number, null, "存在模板以外的数据列");
                }
                // 不执行公式，也不把数字转成字符串猜测原值，否则可能丢失学号的前导零。
                if (cell.getCellType() != CellType.STRING) {
                    return new SourceRow(number, null, HEADERS[column] + "须使用文本格式");
                }
                values[column] = cell.getStringCellValue();
            }
        }
        String error = Arrays.stream(values).allMatch(String::isBlank) ? "空行，请填写学生信息" : null;
        return new SourceRow(number, values, error);
    }

    private record SourceRow(int number, String[] cells, String error) {
    }

    record RowError(int rowNo, String message) {
    }

    record Result(long batchId, int successCount, int failedCount, List<RowError> errors) {
    }
}
