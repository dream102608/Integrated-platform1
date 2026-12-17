package edu.platform.core.auth;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class AuthService {
    // 实训阶段验证码使用固定测试码（需求 2.2 允许），发送时同步输出到后端控制台模拟短信网关。
    static final String SMS_TEST_CODE = "123456";
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    // Session 只存这一份不可变快照，切换身份时一次替换，避免并发请求读到混搭的版本和授权。
    record SessionIdentity(long userId, long version, long grantId) {
        static final String KEY = SessionIdentity.class.getName();
    }

    private final AuthMapper mapper;
    private final PasswordEncoder encoder;
    private final String dummyHash;

    AuthService(AuthMapper mapper, PasswordEncoder encoder) {
        this.mapper = mapper;
        this.encoder = encoder;
        this.dummyHash = encoder.encode("unused-local-password");
    }

    @Transactional(readOnly = true)
    Login login(String account, String password) {
        String normalized = account == null ? "" : account.strip();
        if (normalized.isEmpty() || normalized.length() > 64 || password == null || password.isEmpty()) {
            throw badRequest("请输入有效的账号和密码");
        }
        PasswordRules.checkInputLength(password);
        // A3 开户保留 11 位纯数字给手机号。明确选择唯一索引，不把数字账号和手机合并匹配。
        AccountRow accountRow = mapper.findByAccount(normalized, normalized.matches("[0-9]{11}"));
        boolean matches = encoder.matches(password, accountRow == null ? dummyHash : accountRow.getPasswordHash());
        if (accountRow == null || !matches) {
            throw unauthorized("账号或密码错误");
        }
        return establish(accountRow);
    }

    /** 验证码入口只服务已登记的手机号（FR-01），任何路径都不创建账号。 */
    void sendSmsCode(String mobile) {
        if (mobile == null || !mobile.matches("[0-9]{11}")) {
            throw badRequest("请输入 11 位手机号");
        }
        AccountRow account = mapper.findByAccount(mobile, true);
        if (account == null) {
            throw badRequest("该手机号未注册，不能使用验证码登录");
        }
        log.info("模拟发送验证码 mobile={} code={}", mobile, SMS_TEST_CODE);
    }

    @Transactional(readOnly = true)
    Login smsLogin(String mobile, String code) {
        if (mobile == null || !mobile.matches("[0-9]{11}") || code == null || code.isEmpty()) {
            throw badRequest("请输入手机号和验证码");
        }
        if (!SMS_TEST_CODE.equals(code)) {
            throw unauthorized("验证码错误");
        }
        AccountRow account = mapper.findByAccount(mobile, true);
        if (account == null) {
            throw unauthorized("该手机号未注册，不能使用验证码登录");
        }
        return establish(account);
    }

    /** 两种登录方式共享的会话建立规则：停用禁止登录、必须有有效授权、首次改密限制照旧。 */
    private Login establish(AccountRow accountRow) {
        if (!"ACTIVE".equals(accountRow.getUserStatus())) {
            throw unauthorized("账号已停用，不能登录");
        }
        List<Identity.Grant> grants = grantsOf(accountRow.getId());
        if (grants.isEmpty()) {
            throw unauthorized("账号没有可用授权，不能登录");
        }
        Identity.Grant active = grants.get(0);
        return new Login(identity(accountRow, active.id(), grants), accountRow.getAuthVersion(), active.id());
    }

    @Transactional(readOnly = true)
    Access restore(long userId, long authVersion, long grantId) {
        AccountRow account = mapper.sessionUser(userId);
        if (account == null || account.getAuthVersion() != authVersion) {
            throw unauthorized("登录已失效，请重新登录");
        }
        if (!"ACTIVE".equals(account.getUserStatus())) {
            throw unauthorized("账号已停用，不能继续操作");
        }
        List<Identity.Grant> grants = grantsOf(userId);
        Identity.Grant active = grants.stream().filter(grant -> grant.id() == grantId).findFirst()
                .orElseThrow(() -> unauthorized("当前授权已失效，请重新登录"));
        return new Access(userId, authVersion, grantId, active.roleCode(), active.orgId(),
                account.isMustChangePassword(), identity(account, grantId, grants));
    }

    @Transactional
    Login changePassword(Access access, String oldPassword, String newPassword) {
        AccountRow account = required(access.userId());
        if (account.getAuthVersion() != access.authVersion()) {
            throw unauthorized("登录已失效，请重新登录");
        }
        PasswordRules.check(newPassword);
        PasswordRules.checkInputLength(oldPassword);
        if (!encoder.matches(oldPassword, account.getPasswordHash())) {
            throw badRequest("原密码不正确");
        }
        if (oldPassword.equals(newPassword)) {
            throw badRequest("新密码不能与当前密码相同");
        }
        replacePassword(account, encoder.encode(newPassword), false, access.userId(), "PASSWORD_CHANGED");
        return reload(account.getId(), access.grantId());
    }

    @Transactional
    void resetPassword(Access actor, long targetId, String newPassword) {
        requirePlatformAdmin(actor);
        if (actor.userId() == targetId) {
            throw forbidden("不能重置自己的密码，请使用修改密码");
        }
        AccountRow target = required(targetId);
        PasswordRules.check(newPassword);
        if (encoder.matches(newPassword, target.getPasswordHash())) {
            throw badRequest("新密码不能与当前密码相同");
        }
        replacePassword(target, encoder.encode(newPassword), true, actor.userId(), "PASSWORD_RESET");
    }

    @Transactional
    void changeStatus(Access actor, long targetId, String status) {
        requirePlatformAdmin(actor);
        if (!"ACTIVE".equals(status) && !"DISABLED".equals(status)) {
            throw badRequest("账号状态只能是 ACTIVE 或 DISABLED");
        }
        if (actor.userId() == targetId) {
            throw forbidden("不能修改自己的账号状态");
        }
        AccountRow target = required(targetId);
        if (status.equals(target.getUserStatus())) {
            throw conflict("账号已是该状态");
        }
        if (mapper.updateStatus(targetId, status, target.getAuthVersion()) != 1) {
            throw conflict("账号状态已变化，请刷新后重试");
        }
        mapper.insertAudit(actor.userId(), "ACTIVE".equals(status) ? "ACCOUNT_ENABLED" : "ACCOUNT_DISABLED", targetId);
    }

    Login switchGrant(Access access, Long grantId) {
        if (grantId == null) {
            throw badRequest("请选择授权");
        }
        // 复用本次请求刚核对过的授权和版本，避免二次查询把并发重置后的版本写回旧会话。
        Identity current = access.identity();
        boolean owned = current.grants().stream().anyMatch(grant -> grant.id() == grantId);
        if (!owned) {
            throw forbidden("不能切换到该授权");
        }
        Identity selected = new Identity(current.id(), current.username(), current.realName(),
                current.mustChangePassword(), grantId, current.grants());
        return new Login(selected, access.authVersion(), grantId);
    }

    UserPage page(Access actor, int page, int size) {
        requirePlatformAdmin(actor);
        if (page < 1 || size < 1 || size > 100) {
            throw badRequest("页码须从 1 开始，每页数量为 1 至 100");
        }
        long total = mapper.countUsers();
        List<UserPage.UserItem> records = mapper.pageUsers((page - 1L) * size, size).stream()
                .map(row -> new UserPage.UserItem(row.getId(), row.getUsername(), row.getRealName(),
                        row.getUserStatus(), row.isMustChangePassword()))
                .toList();
        return new UserPage(total, records);
    }

    private Login reload(long userId, long grantId) {
        AccountRow account = required(userId);
        return new Login(identity(account, grantId, grantsOf(userId)), account.getAuthVersion(), grantId);
    }

    private void replacePassword(AccountRow account, String hash, boolean mustChange, long actorId, String action) {
        if (mapper.updatePassword(account.getId(), hash, mustChange, account.getAuthVersion()) != 1) {
            throw conflict("账号状态已变化，请刷新后重试");
        }
        mapper.insertAudit(actorId, action, account.getId());
    }

    private AccountRow required(long userId) {
        AccountRow account = mapper.findById(userId);
        if (account == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "账号不存在");
        }
        return account;
    }

    private List<Identity.Grant> grantsOf(long userId) {
        return mapper.findGrants(userId).stream()
                .map(row -> new Identity.Grant(row.getId(), row.getRoleCode(), row.getRoleName(),
                        row.getOrgId(), row.getOrgName()))
                .toList();
    }

    private Identity identity(AccountRow account, long grantId, List<Identity.Grant> grants) {
        return new Identity(account.getId(), account.getUsername(), account.getRealName(),
                account.isMustChangePassword(), grantId, grants);
    }

    private void requirePlatformAdmin(Access access) {
        if (access.mustChangePassword()) {
            throw forbidden("请先修改密码");
        }
        if (!"PLATFORM_ADMIN".equals(access.roleCode())) {
            throw forbidden("当前身份无权管理账号");
        }
    }

    private static ResponseStatusException unauthorized(String message) {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, message);
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException forbidden(String message) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    record Login(Identity identity, long authVersion, long grantId) {
    }
}
