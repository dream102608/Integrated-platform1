package edu.platform.modules.course;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.platform.core.auth.Access;
import edu.platform.core.modules.ModuleAccess;
import edu.platform.core.org.OrgScope;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class QuestionBankService {
    record Input(Long ownerOrgId, Long courseId, String type, String prompt, List<String> options, String answer,
                 Integer points, String explanation, String difficulty, String tags, String knowledge) {}
    record RowError(int rowNo, String message) {}
    record ImportResult(int total, int imported, int duplicates, List<RowError> errors) {}
    private record Parsed(int rowNo, Input input, String error) {}
    private record Meta(String explanation, String difficulty, String tags, String knowledge) {}

    private final QuestionBankMapper mapper;
    private final OrgScope scope;
    private final ObjectMapper json;
    private final CourseMapper courses;
    private final ModuleAccess access;

    QuestionBankService(QuestionBankMapper mapper, OrgScope scope, ObjectMapper json,
                        CourseMapper courses, ModuleAccess access) {
        this.mapper = mapper;
        this.scope = scope;
        this.json = json;
        this.courses = courses;
        this.access = access;
    }

    @Transactional(readOnly = true)
    List<QuestionBankMapper.BankQuestion> list(Access actor, Long courseId) {
        requireEditor(actor);
        if (courseId != null) requireCourseOwner(actor, courseId);
        return mapper.list(scope.ids(actor), courseId);
    }

    @Transactional(readOnly = true)
    List<QuestionBankMapper.BankQuestion> manage(Access actor, String type, String difficulty,
                                                  String status, String keyword) {
        requireEditor(actor);
        return mapper.manageList(scope.ids(actor), actor.userId(), trimToNull(type), trimToNull(difficulty),
                trimToNull(status), trimToNull(keyword));
    }

    int save(Access actor, Long id, Input input) {
        requireDestination(actor, input.ownerOrgId(), input.courseId());
        Meta meta = meta(input.explanation(), input.difficulty(), input.tags(), input.knowledge());
        validate(input);
        String choices = json.valueToTree(input.options()).toString();
        String answer = input.answer() == null ? "" : input.answer().strip();
        String hash = hash(input.type(), input.prompt());
        if (id == null) {
            if (mapper.insert(input.ownerOrgId(), input.courseId(), actor.userId(), input.type(), input.prompt().strip(),
                    choices, answer, meta.explanation(), meta.difficulty(), meta.tags(), meta.knowledge(),
                    input.points(), hash) == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "同一题库中已有相同题型和题干的题目");
            }
            return 1;
        }
        var owned = ModuleAccess.required(mapper.owned(id));
        requireDestination(actor, owned.ownerOrgId(), owned.courseId());
        if (!java.util.Objects.equals(input.ownerOrgId(), owned.ownerOrgId())
                || !java.util.Objects.equals(input.courseId(), owned.courseId())) throw bad("题目所属题库不能更改");
        ModuleAccess.allow(owned.creatorId() == actor.userId());
        if (!"ACTIVE".equals(owned.status())) throw ModuleAccess.bad("题目已停用");
        return mapper.update(id, input.type(), input.prompt().strip(), choices, answer, meta.explanation(),
                meta.difficulty(), meta.tags(), meta.knowledge(), input.points(), hash);
    }

    void disable(Access actor, long id) {
        var owned = ModuleAccess.required(mapper.owned(id));
        requireDestination(actor, owned.ownerOrgId(), owned.courseId());
        ModuleAccess.allow(owned.creatorId() == actor.userId());
        if (mapper.disable(id) != 1) throw ModuleAccess.bad("题目已停用");
    }

    void enable(Access actor, long id) {
        var owned = ModuleAccess.required(mapper.owned(id));
        requireDestination(actor, owned.ownerOrgId(), owned.courseId());
        ModuleAccess.allow(owned.creatorId() == actor.userId());
        if (mapper.enable(id) != 1) throw ModuleAccess.bad("题目未停用");
    }

    ImportResult importFile(Access actor, Long ownerOrgId, Long courseId, MultipartFile file) {
        requireDestination(actor, ownerOrgId, courseId);
        if (file == null || file.isEmpty() || file.getSize() > 10L * 1024 * 1024
                || file.getOriginalFilename() == null || !file.getOriginalFilename().toLowerCase().endsWith(".xlsx")) {
            throw bad("请选择不超过 10 MB 的 XLSX 文件");
        }
        List<Parsed> parsed = parse(file);
        int imported = 0, duplicates = 0;
        List<RowError> errors = new ArrayList<>();
        for (Parsed row : parsed) {
            if (row.error() != null) {
                errors.add(new RowError(row.rowNo(), row.error()));
                continue;
            }
            Input input = row.input();
            int created = mapper.insert(ownerOrgId, courseId, actor.userId(), input.type(), input.prompt().strip(),
                    json.valueToTree(input.options()).toString(), input.answer().strip(),
                    input.explanation(), input.difficulty(), input.tags(), input.knowledge(), input.points(),
                    hash(input.type(), input.prompt()));
            if (created == 1) imported++;
            else {
                duplicates++;
                errors.add(new RowError(row.rowNo(), "同一题库中已有相同题型和题干的题目"));
            }
        }
        return new ImportResult(parsed.size(), imported, duplicates, errors);
    }

    private List<Parsed> parse(MultipartFile file) {
        try (var input = file.getInputStream(); var workbook = WorkbookFactory.create(input)) {
            if (workbook.getNumberOfSheets() == 0) throw bad("工作簿没有可导入的工作表");
            var sheet = workbook.getSheetAt(0);
            var formatter = new DataFormatter();
            var header = sheet.getRow(sheet.getFirstRowNum());
            String[] expected = {"题型", "题干", "选项A", "选项B", "选项C", "选项D", "正确答案", "默认分值"};
            for (int i = 0; i < expected.length; i++) {
                if (!expected[i].equals(value(header == null ? null : header.getCell(i), formatter))) {
                    throw bad("模板表头应为：题型、题干、选项A、选项B、选项C、选项D、正确答案、默认分值（可选：题目解析、难度、标签、知识点）");
                }
            }
            // 后四列可选，按表头名称定位列号，兼容旧版 8 列模板。
            Map<String, Integer> optional = new HashMap<>();
            if (header != null) {
                for (int i = 8; i < header.getLastCellNum(); i++) {
                    String name = value(header.getCell(i), formatter).strip();
                    if (List.of("题目解析", "难度", "标签", "知识点").contains(name)) optional.put(name, i);
                }
            }
            int maxColumns = 8;
            for (int index : optional.values()) maxColumns = Math.max(maxColumns, index + 1);
            if (sheet.getLastRowNum() > 500) throw bad("单次最多导入 500 行题目");
            List<Parsed> rows = new ArrayList<>();
            for (int index = sheet.getFirstRowNum() + 1; index <= sheet.getLastRowNum(); index++) {
                var row = sheet.getRow(index);
                if (row == null || blank(row, formatter, maxColumns)) continue;
                try {
                    for (int i = 0; i < maxColumns; i++) if (row.getCell(i) != null && row.getCell(i).getCellType() == CellType.FORMULA)
                        throw bad("题库模板不能包含公式");
                    String type = value(row.getCell(0), formatter).strip().toUpperCase();
                    String prompt = value(row.getCell(1), formatter).strip();
                    List<String> optionCells = new ArrayList<>();
                    for (int i = 2; i < 6; i++) optionCells.add(value(row.getCell(i), formatter).strip());
                    int lastOption = -1;
                    for (int i = 0; i < optionCells.size(); i++) if (!optionCells.get(i).isEmpty()) lastOption = i;
                    List<String> options = new ArrayList<>();
                    for (int i = 0; i <= lastOption; i++) {
                        String option = optionCells.get(i);
                        if (option.isEmpty()) throw bad("选项中间不能留空");
                        options.add(option);
                    }
                    String answer = value(row.getCell(6), formatter).strip().toUpperCase();
                    int points = Integer.parseInt(value(row.getCell(7), formatter).strip());
                    String explanation = optionalValue(row, optional, "题目解析", formatter);
                    String difficulty = normalizeDifficulty(optionalValue(row, optional, "难度", formatter));
                    String tags = optionalValue(row, optional, "标签", formatter);
                    String knowledge = optionalValue(row, optional, "知识点", formatter);
                    Input q = new Input(null, null, type, prompt, options, answer, points,
                            explanation, difficulty, tags, knowledge);
                    Meta meta = meta(q.explanation(), q.difficulty(), q.tags(), q.knowledge());
                    validate(q);
                    Input normalized = new Input(null, null, type, prompt, options, answer, points,
                            meta.explanation(), meta.difficulty(), meta.tags(), meta.knowledge());
                    rows.add(new Parsed(index + 1, normalized, null));
                } catch (RuntimeException invalid) {
                    String message;
                    if (invalid instanceof ResponseStatusException status) message = status.getReason();
                    else message = "默认分值格式不正确";
                    rows.add(new Parsed(index + 1, null, message));
                }
            }
            if (rows.isEmpty()) throw bad("模板中没有可导入题目");
            return rows;
        } catch (ResponseStatusException expected) {
            throw expected;
        } catch (IOException | RuntimeException invalid) {
            throw bad("文件不是有效的 XLSX 工作簿");
        }
    }

    private static String optionalValue(Row row, Map<String, Integer> optional, String name, DataFormatter formatter) {
        Integer index = optional.get(name);
        return index == null || row == null ? "" : value(row.getCell(index), formatter).strip();
    }

    private static String normalizeDifficulty(String raw) {
        if (raw == null || raw.isBlank()) return "MEDIUM";
        return switch (raw.strip().toUpperCase(Locale.ROOT)) {
            case "EASY", "简单", "易" -> "EASY";
            case "MEDIUM", "中等", "中" -> "MEDIUM";
            case "HARD", "困难", "难" -> "HARD";
            default -> throw bad("难度只能填写 EASY/MEDIUM/HARD 或 简单/中等/困难");
        };
    }

    private static Meta meta(String explanation, String difficulty, String tags, String knowledge) {
        String exp = trimToNull(explanation);
        String tag = trimToNull(tags);
        String know = trimToNull(knowledge);
        if (exp != null && exp.length() > 1000) throw bad("题目解析不能超过 1000 个字符");
        if (tag != null && tag.length() > 200) throw bad("标签不能超过 200 个字符");
        if (know != null && know.length() > 200) throw bad("知识点不能超过 200 个字符");
        String level = difficulty == null || difficulty.isBlank() ? "MEDIUM" : difficulty.strip().toUpperCase(Locale.ROOT);
        if (!List.of("EASY", "MEDIUM", "HARD").contains(level)) throw bad("难度只能是 EASY、MEDIUM 或 HARD");
        return new Meta(exp, level, tag, know);
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) return null;
        return value.strip();
    }

    private void validate(Input q) {
        if (q.type() == null || !List.of("SINGLE", "MULTIPLE", "BOOLEAN", "TEXT").contains(q.type())
                || q.prompt() == null || q.prompt().isBlank() || q.prompt().length() > 1000
                || q.points() == null || q.points() < 1 || q.points() > 100 || q.options() == null || q.options().size() > 8) {
            throw bad("题型、题干、选项或分值不符合要求");
        }
        String answer = q.answer() == null ? "" : q.answer().strip();
        if ("TEXT".equals(q.type())) {
            if (!q.options().isEmpty() || !answer.isEmpty()) throw bad("主观题不填写选项或标准答案");
            return;
        }
        int count = q.options().size();
        if (count < 2 || q.options().stream().anyMatch(o -> o == null || o.isBlank() || o.length() > 300)
                || q.options().stream().distinct().count() != count
                || ("BOOLEAN".equals(q.type()) && !q.options().equals(List.of("正确", "错误")))) {
            throw bad("选择题至少两个不同选项；判断题选项固定为正确、错误");
        }
        if (answer.isEmpty() || (!"MULTIPLE".equals(q.type()) && answer.length() != 1)
                || ("MULTIPLE".equals(q.type()) && answer.length() < 2)) throw bad("答案数量不符合题型要求");
        int previous = -1;
        for (char letter : answer.toCharArray()) {
            int choice = letter - 'A';
            if (choice <= previous || choice >= count) throw bad("答案应按选项字母顺序填写且不能重复");
            previous = choice;
        }
    }

    private void requireEditor(Access actor) {
        if (!List.of("PLATFORM_ADMIN", "SCHOOL_ADMIN", "COLLEGE_ADMIN", "TEACHER").contains(actor.roleCode()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前身份不能维护题库");
    }

    private void requireDestination(Access actor, Long ownerOrgId, Long courseId) {
        requireEditor(actor);
        if (ownerOrgId != null && courseId != null) throw bad("题目只能属于公共/组织题库或单门课程题库");
        if (courseId != null) {
            requireCourseOwner(actor, courseId);
            return;
        }
        if (ownerOrgId == null) {
            ModuleAccess.allow("PLATFORM_ADMIN".equals(actor.roleCode()));
        } else authorizeOwner(actor, ownerOrgId);
    }

    private void requireCourseOwner(Access actor, long courseId) {
        var course = ModuleAccess.required(courses.materialScope(courseId));
        access.staff(actor, course.classId());
        ModuleAccess.allow(course.creatorId() == actor.userId());
        ModuleAccess.check("DRAFT".equals(course.status()) || "REJECTED".equals(course.status()),
                "课程开放或审核中不能维护课程题库");
    }

    private void authorizeOwner(Access actor, Long ownerOrgId) {
        if (ownerOrgId == null) ModuleAccess.allow("PLATFORM_ADMIN".equals(actor.roleCode()));
        else scope.requireVisible(actor, ownerOrgId);
    }

    private static String value(Cell cell, DataFormatter formatter) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return "";
        if (cell.getCellType() == CellType.FORMULA) throw bad("题库模板不能包含公式");
        return formatter.formatCellValue(cell);
    }

    private static boolean blank(Row row, DataFormatter formatter, int maxColumns) {
        for (int i = 0; i < maxColumns; i++) {
            if (row.getCell(i) != null && !formatter.formatCellValue(row.getCell(i)).isBlank()) return false;
        }
        return true;
    }

    private static String hash(String type, String prompt) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((type + "\n" + prompt.strip().toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("运行环境不支持 SHA-256", impossible);
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}