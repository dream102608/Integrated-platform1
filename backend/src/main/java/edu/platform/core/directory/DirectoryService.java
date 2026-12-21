package edu.platform.core.directory;

import static edu.platform.core.directory.DirectoryRules.badRequest;
import static java.util.stream.Collectors.groupingBy;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import edu.platform.core.auth.Access;
import edu.platform.core.auth.PasswordRules;
import edu.platform.core.directory.DirectoryMapper.Audit;
import edu.platform.core.directory.DirectoryMapper.Binding;
import edu.platform.core.directory.DirectoryMapper.Filter;
import edu.platform.core.directory.DirectoryMapper.Org;
import edu.platform.core.directory.DirectoryMapper.PersonRow;
import edu.platform.core.org.OrgScope;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class DirectoryService {
    private final DirectoryMapper mapper;
    private final OrgScope scope;
    private final PasswordEncoder encoder;

    DirectoryService(DirectoryMapper mapper, OrgScope scope, PasswordEncoder encoder) {
        this.mapper = mapper;
        this.scope = scope;
        this.encoder = encoder;
    }

    /** 同一只读事务内查询总数、人员和授权，三者使用相同的数据库快照。 */
    @Transactional(readOnly = true)
    DirectoryPage page(Access actor, int page, int size, String keyword) {
        if (page < 1 || size < 1 || size > 100) {
            throw badRequest("页码须从 1 开始，每页数量为 1 至 100");
        }
        boolean selfOnly = "STUDENT".equals(actor.roleCode());
        List<Long> orgIds = selfOnly ? List.of() : scope.ids(actor);
        Filter filter = new Filter(selfOnly ? actor.userId() : null, orgIds, keyword.strip());
        long total = mapper.countPeople(filter);
        long offset = (page - 1L) * size;
        if (offset >= total) {
            return new DirectoryPage(total, List.of());
        }
        List<PersonRow> rows = mapper.people(filter, offset, size);
        Map<Long, List<Binding>> byUser = mapper.bindings(rows.stream().map(PersonRow::id).toList())
                .stream().collect(groupingBy(Binding::userId));
        Set<Long> visible = Set.copyOf(orgIds);
        boolean admin = scope.isAdmin(actor);
        List<DirectoryPage.Person> people = rows.stream().map(row -> {
            List<Binding> roles = byUser.getOrDefault(row.id(), List.of());
            boolean editable = admin && DirectoryRules.editable(actor, row.id(), row.orgId(), visible, roles);
            String mobile = admin || actor.userId() == row.id() ? row.mobile() : null;
            return new DirectoryPage.Person(row.id(), row.username(), row.realName(), mobile,
                    row.orgId(), row.orgName(), row.studentNo(), row.schoolStatus(), row.userStatus(),
                    roles.stream().map(Binding::roleCode).distinct().toList(), editable,
                    row.major(), row.grade(), row.enrollmentYear());
        }).toList();
        return new DirectoryPage(total, people);
    }

    /** 一个账号一次事务：新增用户、绑定指定单位上的角色、写审计，任一步失败都不留半个账号。 */
    @Transactional
    long create(Access actor, DirectoryController.Create request) {
        scope.requireAdmin(actor);
        String orgType = DirectoryRules.requiredOrgType(actor, request.roleCode());
        boolean student = "STUDENT".equals(request.roleCode());
        DirectoryUser user = new DirectoryUser();
        user.username = DirectoryRules.username(request.username());
        user.realName = DirectoryRules.realName(request.realName());
        user.mobile = DirectoryRules.mobile(request.mobile());
        user.studentNo = DirectoryRules.studentNo(request.studentNo(), student);
        user.schoolStatus = student ? "IN_SCHOOL" : null;
        user.orgId = request.orgId();
        user.schoolId = schoolOf(actor, user.orgId, orgType);
        user.mustChangePassword = true;
        long id = persist(user, request.roleCode(), request.password());
        mapper.audit(new Audit(actor.userId(), "USER_CREATED", "USER", id));
        return id;
    }

    /** 班级、学校和学号仍以邀请为准。学生填写的姓名同时写入登录账号。 */
    long createInvitedStudent(RegistrationMapper.Invitation invite, String realName, String password) {
        String name = DirectoryRules.registrationName(realName);
        DirectoryUser user = new DirectoryUser();
        user.username = name;
        user.realName = name;
        user.mobile = invite.mobile();
        user.studentNo = invite.studentNo();
        user.schoolStatus = "IN_SCHOOL";
        user.orgId = invite.classId();
        user.schoolId = invite.schoolId();
        user.mustChangePassword = false;
        return persist(user, "STUDENT", password);
    }

    /** 管理员单条新增、Excel 导入与自助注册共用同一组唯一性、密码和授权写入规则。 */
    private long persist(DirectoryUser user, String roleCode, String password) {
        PasswordRules.check(password);
        long roleId = enabledRole(roleCode);

        // 预查用于指出具体重复字段；两个并发请求可能都通过预查，最终由数据库唯一键裁决。
        String duplicate = mapper.duplicateReason(user);
        if ("用户名已存在".equals(duplicate) && user.username.equals(user.realName)) {
            duplicate = "姓名已被注册";
        }
        if (duplicate != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, duplicate);
        }
        user.passwordHash = encoder.encode(password);
        try {
            mapper.insert(user);
        } catch (DuplicateKeyException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "用户名、手机号或本校学号已存在");
        }
        mapper.bind(user.id, roleId, user.orgId);
        return user.id;
    }

    @Transactional
    void edit(Access actor, long id, DirectoryController.Edit request) {
        scope.requireAdmin(actor);
        Long orgId = mapper.lockUserOrg(id);
        if (orgId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "账号不存在");
        }
        mapper.lockOrg(orgId);
        List<Binding> roles = mapper.bindings(List.of(id));
        if (!DirectoryRules.editable(actor, id, orgId, Set.copyOf(scope.ids(actor)), roles)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只能维护授权范围内的其他下级账号");
        }
        boolean student = roles.stream().anyMatch(role -> "STUDENT".equals(role.roleCode()));
        DirectoryRules.checkSchoolStatus(request.schoolStatus(), student);
        String major = student ? optional(request.major(), 100, "专业") : null;
        String grade = student ? optional(request.grade(), 20, "年级") : null;
        Integer enrollmentYear = student ? request.enrollmentYear() : null;
        if (enrollmentYear != null && (enrollmentYear < 1900 || enrollmentYear > 2100)) {
            throw badRequest("入学年份格式不正确");
        }
        // 显式 SET 可将手机号、专业等清为 NULL。只更新资料列，离校不影响登录、密码与既有授权。
        UpdateWrapper<DirectoryUser> update = new UpdateWrapper<DirectoryUser>()
                .eq("id", id)
                .set("real_name", DirectoryRules.realName(request.realName()))
                .set("mobile", DirectoryRules.mobile(request.mobile()))
                .set("school_status", request.schoolStatus())
                .set("major", major)
                .set("grade", grade)
                .set("enrollment_year", enrollmentYear);
        try {
            mapper.update(null, update);
        } catch (DuplicateKeyException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "手机号已存在");
        }
        mapper.audit(new Audit(actor.userId(), "USER_UPDATED", "USER", id));
    }

    /** 模板通过后才建立批次。整批参数有误时直接拒绝，不给每行重复报同一个错误。 */
    @Transactional
    long openBatch(Access actor, long orgId) {
        studentSchool(actor, orgId);
        Audit batch = new Audit(actor.userId(), "STUDENT_IMPORT", "ORG", orgId);
        mapper.audit(batch);
        return batch.id;
    }

    long studentSchool(Access actor, Long orgId) {
        scope.requireAdmin(actor);
        long school = schoolOf(actor, orgId, DirectoryRules.requiredOrgType(actor, "STUDENT"));
        enabledRole("STUDENT");
        return school;
    }

    private long enabledRole(String code) {
        Long id = mapper.activeRoleId(code);
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "所选角色未启用");
        }
        return id;
    }

    /**
     * school_id 必须从实际组织父链推导，不能相信请求给出的学校或用当前管理员的学校替代。
     * 从目标向上逐级检查，可同时拦住把教师绑定到学院、把学生绑定到学校等错误。
     */
    private static String optional(String value, int max, String label) {
        if (value == null || value.isBlank()) return null;
        String text = value.strip();
        if (text.length() > max) throw badRequest(label + "不能超过 " + max + " 个字符");
        return text;
    }

    private Long schoolOf(Access actor, Long orgId, String requiredType) {
        if (orgId == null || orgId < 1) {
            throw badRequest("请选择所属组织");
        }
        Org org = mapper.lockOrg(orgId);
        if (org == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "所属组织不存在");
        }
        scope.requireVisible(actor, orgId);
        if ("PLATFORM".equals(requiredType)) {
            if (!"PLATFORM".equals(org.orgType()) || !"ACTIVE".equals(org.status())
                    || !"PLATFORM_ADMIN".equals(actor.roleCode()) || actor.orgId() != orgId) {
                throw badRequest("平台超级管理员只能绑定在平台根组织");
            }
            return null;
        }
        long id = orgId;
        String expected = requiredType;
        while (org != null && expected.equals(org.orgType()) && org.parentId() != null) {
            if (!"ACTIVE".equals(org.status())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "所属组织或上级组织已停用");
            }
            if ("SCHOOL".equals(expected)) {
                if (org.parentId() != 1L) {
                    break;
                }
                return id;
            }
            expected = "CLASS".equals(expected) ? "COLLEGE" : "SCHOOL";
            id = org.parentId();
            org = mapper.lockOrg(id);
        }
        throw badRequest("角色与组织层级不匹配：学校管理员选学校，学院管理员选学院，教师和学生选班级");
    }
}
