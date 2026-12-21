package edu.platform.modules.resource;

import static edu.platform.core.modules.ModuleAccess.*;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import edu.platform.core.auth.Access;
import edu.platform.core.file.FileInfo;
import edu.platform.core.file.UserFileService;
import edu.platform.core.modules.CourseLinkAccess;
import edu.platform.core.modules.ModuleAccess;
import edu.platform.core.modules.ModuleEntry;
import edu.platform.core.notification.NotificationService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class ResourceService implements ModuleEntry {
    record Input(Long ownerOrgId, String title, String resourceType, String description, String tags) {}
    record View(@JsonUnwrapped ResourceMapper.Resource resource, List<FileInfo> files,
                List<Long> courseIds, boolean manager) {}

    private final ResourceMapper mapper;
    private final ModuleAccess access;
    private final UserFileService files;
    private final NotificationService notifications;
    private final ObjectProvider<CourseLinkAccess> courseLinks;

    ResourceService(ResourceMapper mapper, ModuleAccess access, UserFileService files,
                    NotificationService notifications, ObjectProvider<CourseLinkAccess> courseLinks) {
        this.mapper = mapper;
        this.access = access;
        this.files = files;
        this.notifications = notifications;
        this.courseLinks = courseLinks;
    }

    @Override public String id() { return "resource"; }
    @Override public boolean visibleTo(Access actor) { return true; }

    @Override
    @Transactional(readOnly = true)
    public Summary summarize(Access actor, List<Long> orgIds) {
        return isStudent(actor) ? new Summary(0, null, null)
                : Summary.staff(mapper.pending(orgIds, actor.userId()));
    }

    @Transactional(readOnly = true)
    List<View> list(Access actor, String keyword, String type) {
        keyword = cleanFilter(keyword, 100);
        type = cleanFilter(type, 40);
        List<ResourceMapper.Resource> rows;
        if (isStudent(actor)) {
            rows = mapper.studentList(actor.orgId(), actor.userId(), keyword, type);
        } else {
            requireManager(actor);
            Map<Long, ResourceMapper.Resource> visible = new LinkedHashMap<>();
            mapper.staffList(access.visible(actor), actor.userId(), keyword, type)
                    .forEach(row -> visible.put(row.id(), row));
            mapper.studentList(actor.orgId(), actor.userId(), keyword, type)
                    .forEach(row -> visible.putIfAbsent(row.id(), row));
            rows = new ArrayList<>(visible.values());
        }
        if (rows.isEmpty()) return List.of();
        List<Long> ids = rows.stream().map(ResourceMapper.Resource::id).toList();
        Map<Long, List<FileInfo>> fileMap = mapper.files(ids).stream().collect(Collectors.groupingBy(
                ResourceMapper.Attachment::resourceId, HashMap::new, Collectors.mapping(file ->
                        new FileInfo(file.id(), file.originalName(), file.fileSize(), file.createdAt()), Collectors.toList())));
        return rows.stream().map(resource -> new View(resource, fileMap.getOrDefault(resource.id(), List.of()), mapper.courseIds(resource.id()),
                !isStudent(actor))).toList();
    }

    Created save(Access actor, Long id, Input input) {
        requireManager(actor);
        String title = input.title() == null ? "" : input.title().strip();
        String type = input.resourceType() == null ? "" : input.resourceType().strip();
        String description = input.description() == null ? "" : input.description().strip();
        String tags = input.tags() == null ? "" : input.tags().strip();
        if (title.isBlank() || title.length() > 120 || !type.matches("[\\p{L}\\p{N}_-]{1,40}")
                || description.isBlank() || description.length() > 2000 || tags.length() > 500) {
            throw bad("请填写有效的资源名称、类型、说明和标签");
        }
        if (id == null) {
            long owner = input.ownerOrgId() == null ? actor.orgId() : input.ownerOrgId();
            access.requireConfiguredScope(actor, owner);
            mapper.create(owner, actor.userId(), title, type, description, tags);
            long created = mapper.insertedId();
            access.audit(actor, "RESOURCE_SAVED", "RESOURCE", created, owner);
            return new Created(created);
        }
        ResourceMapper.Resource current = editable(actor, id);
        if (input.ownerOrgId() != null && input.ownerOrgId() != current.ownerOrgId()) throw bad("资源归属范围不能修改");
        mapper.edit(id, title, type, description, tags);
        access.audit(actor, "RESOURCE_SAVED", "RESOURCE", id, current.ownerOrgId());
        return new Created(id);
    }

    void submit(Access actor, long id) {
        ResourceMapper.Resource resource = editable(actor, id);
        mapper.transition(id, "PENDING", null);
        access.audit(actor, "RESOURCE_SUBMITTED", "RESOURCE", id, resource.ownerOrgId());
    }

    void review(Access actor, long id, Decision decision) {
        requireManager(actor);
        ResourceMapper.Resource resource = required(mapper.find(id, actor.userId()));
        access.reviewScope(actor, resource.ownerOrgId());
        allow(actor.userId() != resource.creatorId());
        check("PENDING".equals(resource.status()), "资源不在待审核状态");
        String status = decision.approved() ? "PUBLISHED" : "REJECTED";
        String reason = decision.comment();
        mapper.review(id, actor.userId(), decision.approved() ? "APPROVED" : "REJECTED", reason);
        mapper.transition(id, status, reason);
        access.audit(actor, "RESOURCE_" + status, "RESOURCE", id, resource.ownerOrgId());
        String outcome = decision.approved() ? "资源审核通过" : "资源需要修改";
        notifications.send(resource.creatorId(), "SYSTEM", outcome,
                resource.title() + (reason == null ? "" : "，原因：" + reason), "RESOURCE", id);
    }

    List<FileInfo> upload(Access actor, long id, List<MultipartFile> uploads) {
        ResourceMapper.Resource resource = editable(actor, id);
        if (uploads == null || uploads.isEmpty() || uploads.size() > 5) throw bad("请选择 1 至 5 个资源附件");
        if (uploads.stream().filter(java.util.Objects::nonNull).mapToLong(MultipartFile::getSize).sum()
                > 25L * 1024 * 1024) throw bad("资源附件总大小不能超过 25 MB");
        List<FileInfo> result = uploads.stream().map(file ->
                files.uploadForBusiness(actor, "TEACHING_RESOURCE", id, file)).toList();
        access.audit(actor, "RESOURCE_FILES_UPLOADED", "RESOURCE", id, resource.ownerOrgId());
        return result;
    }

    void favorite(Access actor, long id, boolean desired) {
        check("PUBLISHED".equals(readable(actor, id).status()), "仅已发布资源可收藏");
        if (desired) mapper.favorite(id, actor.userId());
        else mapper.unfavorite(id, actor.userId());
    }

    void rate(Access actor, long id, int rating, String comment) {
        check("PUBLISHED".equals(readable(actor, id).status()), "仅已发布资源可评价");
        String text = comment == null ? "" : comment.strip();
        if (rating < 1 || rating > 5 || text.length() > 500) throw bad("评分须为 1 至 5 星，评语不超过 500 字");
        mapper.feedback(id, actor.userId(), rating, text);
    }

    void linkCourse(Access actor, long id, long courseId) {
        ResourceMapper.Resource resource = linkable(actor, id);
        CourseLinkAccess provider = courseLinks.getIfAvailable();
        if (provider == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "在线课程模块未启用");
        provider.requireResourceLink(actor, courseId, resource.ownerOrgId());
        check(mapper.linkCourse(id, courseId) == 1, "课程已经关联");
    }

    void unlinkCourse(Access actor, long id, long courseId) {
        linkable(actor, id);
        check(mapper.unlinkCourse(id, courseId) == 1, "课程关联不存在");
    }

    private ResourceMapper.Resource linkable(Access actor, long id) {
        requireManager(actor);
        ResourceMapper.Resource resource = required(mapper.find(id, actor.userId()));
        allow(resource.creatorId() == actor.userId());
        allow(access.includes(resource.ownerOrgId(), actor.orgId()) || access.visible(actor).contains(resource.ownerOrgId()));
        check(!"DISABLED".equals(resource.status()), "已停用资源不能关联课程");
        return resource;
    }

    @Transactional(readOnly = true)
    ResourceMapper.Stats stats(Access actor) {
        org.springframework.util.Assert.notNull(actor, "actor");
        requireManager(actor);
        access.requireConfiguredScope(actor, actor.orgId());
        return mapper.stats(access.visible(actor));
    }

    private ResourceMapper.Resource editable(Access actor, long id) {
        requireManager(actor);
        ResourceMapper.Resource resource = required(mapper.find(id, actor.userId()));
        allow(resource.creatorId() == actor.userId());
        allow(access.includes(resource.ownerOrgId(), actor.orgId()) || access.visible(actor).contains(resource.ownerOrgId()));
        check("DRAFT".equals(resource.status()) || "REJECTED".equals(resource.status()), "仅草稿或驳回资源可编辑");
        return resource;
    }

    private ResourceMapper.Resource readable(Access actor, long id) {
        ResourceMapper.Resource resource = required(mapper.find(id, actor.userId()));
        if (isStudent(actor)) {
            allow("PUBLISHED".equals(resource.status()) && access.includes(resource.ownerOrgId(), actor.orgId()));
        } else {
            requireManager(actor);
            allow(access.includes(resource.ownerOrgId(), actor.orgId()) || access.visible(actor).contains(resource.ownerOrgId()));
        }
        return resource;
    }

    private static boolean isStudent(Access actor) { return ModuleAccess.student(actor); }

    private static void requireManager(Access actor) {
        if (!List.of("PLATFORM_ADMIN", "SCHOOL_ADMIN", "COLLEGE_ADMIN", "TEACHER").contains(actor.roleCode()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前身份不能管理教学资源");
    }

    private static String cleanFilter(String value, int max) {
        if (value == null || value.isBlank()) return null;
        String clean = value.strip();
        if (clean.length() > max) throw bad("筛选条件过长");
        return clean;
    }
}
