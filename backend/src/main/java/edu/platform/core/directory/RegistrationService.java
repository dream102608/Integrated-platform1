package edu.platform.core.directory;

import edu.platform.core.auth.Access;
import edu.platform.core.directory.RegistrationMapper.Invitation;
import edu.platform.core.org.OrgScope;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class RegistrationService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final RegistrationMapper invitations;
    private final DirectoryService directory;
    private final DirectoryMapper users;
    private final OrgScope scope;

    RegistrationService(RegistrationMapper invitations, DirectoryService directory,
                        DirectoryMapper users, OrgScope scope) {
        this.invitations = invitations;
        this.directory = directory;
        this.users = users;
        this.scope = scope;
    }

    record Issue(Long orgId, String studentNo, String realName, String mobile) {}
    record Issued(String inviteCode, LocalDateTime expiresAt) {}
    record Register(String inviteCode, String studentNo, String realName, String password) {}
    record Registered(String realName) {}

    @Transactional(isolation = Isolation.READ_COMMITTED)
    Issued issue(Access actor, Issue input) {
        long school = directory.studentSchool(actor, input.orgId());
        DirectoryUser student = new DirectoryUser();
        student.schoolId = school;
        student.studentNo = DirectoryRules.studentNo(input.studentNo(), true);
        student.mobile = DirectoryRules.mobile(input.mobile());
        student.realName = DirectoryRules.realName(input.realName());

        var previous = invitations.previous(school, student.studentNo);
        if (previous != null) {
            // 不允许另一个学院仅凭相同学号替换一份自己无权管理的邀请。
            scope.requireVisible(actor, previous.classId());
            if (previous.usedBy() != null) throw conflict("该学生已完成注册");
        }
        String duplicate = users.duplicateReason(student);
        if (duplicate != null) throw conflict(duplicate);

        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        String code = HexFormat.of().formatHex(bytes);
        LocalDateTime expires = LocalDateTime.now().plusHours(24).withNano(0);
        var invite = new Invitation(school, input.orgId(), student.studentNo, student.realName,
                student.mobile, digest(code), actor.grantId(), expires);
        if (previous == null) {
            invitations.insert(invite);
        } else if (invitations.replace(invite) != 1) {
            throw conflict("邀请已变化，请刷新后重试");
        }
        // 审计只记录签发人和目标班级，明文邀请码仅在本次响应中展示。
        users.audit(new DirectoryMapper.Audit(actor.userId(), "INVITE_ISSUED", "ORG", input.orgId()));
        return new Issued(code, expires);
    }

    @Transactional
    Registered register(Register input) {
        String code = input.inviteCode() == null ? "" : input.inviteCode().strip().toLowerCase(Locale.ROOT);
        if (!code.matches("[a-f0-9]{32}")) throw invalid();
        Invitation invite = invitations.lock(digest(code));
        if (invite == null || !invite.expiresAt().isAfter(LocalDateTime.now())
                || input.studentNo() == null || !invite.studentNo().equals(input.studentNo().strip())
                || invitations.validGrant(invite) == null) {
            throw invalid();
        }
        long userId = directory.createInvitedStudent(invite, input.realName(), input.password());
        // BCrypt 计算期间也可能过期：核销失败必须连同用户、授权一起回滚。
        if (invitations.consume(invite.codeHash(), userId, LocalDateTime.now()) != 1) throw invalid();
        users.audit(new DirectoryMapper.Audit(userId, "STUDENT_REGISTERED", "USER", userId));
        return new Registered(input.realName().strip());
    }

    private static String digest(String code) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("运行环境不支持 SHA-256", impossible);
        }
    }

    private static ResponseStatusException invalid() {
        return DirectoryRules.badRequest("邀请码无效、已过期或学号不匹配，请联系管理员");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
