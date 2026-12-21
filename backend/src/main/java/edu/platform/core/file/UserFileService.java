package edu.platform.core.file;

import edu.platform.core.auth.Access;
import edu.platform.core.file.UserFileMapper.StoredFile;
import edu.platform.core.org.OrgScope;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserFileService {
    private static final Logger log = LoggerFactory.getLogger(UserFileService.class);
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private final UserFileMapper mapper;
    private final OrgScope scope;
    private final Path root;
    private final Map<String, BusinessFileAccess> businessPolicies;

    UserFileService(UserFileMapper mapper, OrgScope scope, @Value("${platform.file-root}") String root,
                    List<BusinessFileAccess> businessPolicies) {
        this.mapper = mapper;
        this.scope = scope;
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.businessPolicies = businessPolicies.stream()
                .collect(Collectors.toUnmodifiableMap(BusinessFileAccess::businessType, Function.identity()));
    }

    List<FileInfo> list(Access actor, long userId) {
        requireAccess(actor, userId);
        return mapper.list(userId);
    }

    /** 资料属于目标用户，不属于代传的管理员。即便教师能看班级名册，也不能代看学生的附件。 */
    private void requireAccess(Access actor, long userId) {
        if (actor.userId() != userId) scope.requireAdmin(actor);
        Long orgId = mapper.ownerOrg(userId);
        if (orgId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "资料所属用户不存在");
        }
        if (actor.userId() != userId) scope.requireVisible(actor, orgId);
    }

    @Transactional
    FileInfo upload(Access actor, long userId, MultipartFile file) {
        requireAccess(actor, userId);
        return store(actor, "USER", userId, file);
    }

    @Transactional
    public FileInfo uploadForBusiness(Access actor, String bizType, long bizId, MultipartFile file) {
        BusinessFileAccess policy = policy(bizType);
        policy.requireUpload(actor, bizId);
        return store(actor, bizType, bizId, file);
    }

    private FileInfo store(Access actor, String bizType, long bizId, MultipartFile file) {
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "附件不能为空");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "上传文件不能超过 10 MB");
        }
        String name = file.getOriginalFilename();
        FileFormat format = FileFormat.of(name);
        String key = UUID.randomUUID().toString().replace("-", "");
        Path path = root.resolve(key);
        byte[] bytes;
        try {
            bytes = file.getBytes();
            Files.createDirectories(root);
            // 先独占创建，再登记回滚清理；同名原件可多次上传，已有磁盘文件绝不覆盖或误删。
            try (var output = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
                cleanUpOnRollback(path);
                output.write(bytes);
            }
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "附件保存失败，请联系管理员");
        }
        format.verify(bytes, path);
        var stored = new StoredFile(bizId, bizType, name, key, format.contentType, bytes.length, checksum(bytes));
        mapper.insert(stored, actor.userId());
        FileInfo info = mapper.uploaded(key, bizType);
        mapper.audit(actor.userId(), info.id());
        return info;
    }

    // 本地文件不会跟随数据库自动回滚。等最外层事务结束再处理，覆盖写盘中断、格式校验、
    // 元数据或审计写入失败，以及方法正常返回后事务才回滚的情况。
    private void cleanUpOnRollback(Path path) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) return;
                try {
                    Files.deleteIfExists(path);
                } catch (IOException failure) {
                    log.error("回滚时清理附件失败，存储标识：{}", path.getFileName());
                }
            }
        });
    }

    Download download(Access actor, long id) {
        return read(actor, id, "DOWNLOAD", false);
    }

    Download preview(Access actor, long id) {
        return read(actor, id, "PREVIEW", true);
    }

    private Download read(Access actor, long id, String action, boolean inline) {
        StoredFile file = mapper.find(id);
        if (file == null) throw missing();
        BusinessFileAccess businessPolicy = null;
        if ("USER".equals(file.bizType())) requireAccess(actor, file.bizId());
        else {
            businessPolicy = policy(file.bizType());
            businessPolicy.requireRead(actor, file.bizId());
        }
        if (inline && !List.of("image/png", "image/jpeg", "application/pdf").contains(file.contentType())) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "该文件类型不支持浏览器预览，请下载后查看");
        }
        // 即使存储记录异常，也只读取本目录下由本服务生成的普通文件，不跟随符号链接。
        if (!file.storageKey().matches("[0-9a-f]{32}")) throw missing();
        Path path = root.resolve(file.storageKey());
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw missing();
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            // 文件上限固定，返回前完整核对大小与 SHA-256，避免已向浏览器发出 200 才发现损坏。
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES || bytes.length != file.fileSize()
                    || !checksum(bytes).equals(file.checksum())) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "附件校验失败，请联系管理员");
            }
            if (businessPolicy != null) businessPolicy.recordUse(actor, file.bizId(), action);
            return new Download(file.originalName(), file.contentType(), bytes);
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "附件读取失败，请联系管理员");
        }
    }

    private static String checksum(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("运行环境不支持 SHA-256", impossible);
        }
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "附件不存在");
    }

    private BusinessFileAccess policy(String businessType) {
        BusinessFileAccess policy = businessPolicies.get(businessType);
        if (policy == null) throw missing();
        return policy;
    }

    record Download(String name, String contentType, byte[] bytes) {}
}
