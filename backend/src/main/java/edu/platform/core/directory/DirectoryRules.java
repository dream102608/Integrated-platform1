package edu.platform.core.directory;

import edu.platform.core.auth.Access;
import edu.platform.core.directory.DirectoryMapper.Binding;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 单条新增、导入和编辑共用相同的数据规范与角色边界。 */
final class DirectoryRules {
    private static final Set<String> PLATFORM_TARGETS =
            Set.of("PLATFORM_ADMIN", "SCHOOL_ADMIN", "COLLEGE_ADMIN", "TEACHER", "STUDENT");
    private static final Set<String> SCHOOL_TARGETS = Set.of("COLLEGE_ADMIN", "TEACHER", "STUDENT");
    private static final Set<String> COLLEGE_TARGETS = Set.of("TEACHER", "STUDENT");

    private DirectoryRules() {
    }

    private static boolean lowerRole(Access actor, String roleCode) {
        return switch (actor.roleCode()) {
            case "PLATFORM_ADMIN" -> PLATFORM_TARGETS.contains(roleCode);
            case "SCHOOL_ADMIN" -> SCHOOL_TARGETS.contains(roleCode);
            case "COLLEGE_ADMIN" -> COLLEGE_TARGETS.contains(roleCode);
            default -> false;
        };
    }

    static String requiredOrgType(Access actor, String roleCode) {
        if (roleCode == null || !(PLATFORM_TARGETS.contains(roleCode) || "PLATFORM_ADMIN".equals(roleCode))) {
            throw badRequest("请选择有效角色");
        }
        if (!lowerRole(actor, roleCode)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前身份不能创建该角色");
        }
        return switch (roleCode) {
            case "PLATFORM_ADMIN" -> "PLATFORM";
            case "SCHOOL_ADMIN" -> "SCHOOL";
            case "COLLEGE_ADMIN" -> "COLLEGE";
            default -> "CLASS";
        };
    }

    // 资料是账号级的。除了归属单位可见，所有授权都必须是当前管理员范围内的下级角色。
    static boolean editable(Access actor, long userId, long orgId, Set<Long> visible, List<Binding> roles) {
        return userId != actor.userId() && visible.contains(orgId) && !roles.isEmpty()
                && roles.stream().allMatch(role ->
                        lowerRole(actor, role.roleCode()) && visible.contains(role.scopeOrgId()));
    }

    static String username(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._-]{3,64}") || value.matches("[0-9]{11}")) {
            throw badRequest("用户名须为 3 至 64 位字母、数字、点、下划线或短横线，不能为 11 位纯数字");
        }
        return value;
    }

    /** 自助注册不再另设用户名，姓名同时作为登录账号。11 位纯数字留给手机号登录。 */
    static String registrationName(String value) {
        String name = value == null ? "" : value.strip();
        int length = name.isEmpty() ? 0 : name.codePointCount(0, name.length());
        if (length < 1 || length > 50 || name.matches("[0-9]{11}")) {
            throw badRequest("姓名不能为空，最长 50 个字符，且不能为 11 位纯数字");
        }
        return name;
    }

    static String realName(String value) {
        String name = value == null ? "" : value.strip();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 100) {
            throw badRequest("姓名须为 1 至 100 个字符");
        }
        return name;
    }

    static String mobile(String value) {
        // MySQL 唯一键允许多个 NULL。不能把多个空手机号都写成相同的空字符串。
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!value.matches("1[0-9]{10}")) {
            throw badRequest("手机号须为以 1 开头的 11 位数字");
        }
        return value;
    }

    static String studentNo(String value, boolean student) {
        String number = value == null ? "" : value.strip();
        if (!student) {
            if (!number.isEmpty()) {
                throw badRequest("非学生账号不能填写学号");
            }
            return null;
        }
        if (number.isEmpty() || number.codePointCount(0, number.length()) > 64) {
            throw badRequest("学号须为 1 至 64 个字符");
        }
        return number;
    }

    static void checkSchoolStatus(String status, boolean student) {
        if (student && !"IN_SCHOOL".equals(status) && !"LEFT".equals(status)) {
            throw badRequest("学籍状态只能是 IN_SCHOOL 或 LEFT");
        }
        if (!student && status != null) {
            throw badRequest("非学生账号的学籍状态必须为空");
        }
    }

    static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
