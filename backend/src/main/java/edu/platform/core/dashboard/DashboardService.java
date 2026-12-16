package edu.platform.core.dashboard;

import edu.platform.core.auth.Access;
import edu.platform.core.modules.ModuleEntry;
import edu.platform.core.org.OrgScope;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DashboardService {
    record Snapshot(int orgCount, long userCount, long studentCount, long activeCount,
                    Long pendingPasswordCount, List<DashboardMapper.Activity> recentActions, List<String> modules) {}

    private final OrgScope scope;
    private final DashboardMapper mapper;
    private final List<ModuleEntry> modules;

    DashboardService(OrgScope scope, DashboardMapper mapper, List<ModuleEntry> modules) {
        this.scope = scope;
        this.mapper = mapper;
        this.modules = modules;
    }

    @Transactional(readOnly = true)
    public Snapshot load(Access actor) {
        List<Long> orgIds = scope.ids(actor);
        Long selfId = "STUDENT".equals(actor.roleCode()) ? actor.userId() : null;
        var counts = mapper.counts(orgIds, selfId);
        // null 表示该指标不可见，与实际没有待改密人员的 0 区分。
        Long pending = scope.isAdmin(actor) ? counts.pending() : null;
        List<String> entries = modules.stream().filter(module -> module.visibleTo(actor))
                .map(ModuleEntry::id).distinct().sorted().toList();
        return new Snapshot(orgIds.size(), counts.users(), counts.students(), counts.active(),
                pending, mapper.recent(actor.userId()), entries);
    }
}
