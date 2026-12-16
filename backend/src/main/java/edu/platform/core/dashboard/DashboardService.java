package edu.platform.core.dashboard;

import edu.platform.core.auth.Access;
import edu.platform.core.modules.ModuleEntry;
import edu.platform.core.org.OrgScope;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DashboardService {
    record Snapshot(int orgCount, long userCount, long studentCount, long activeCount,
                    Long pendingPasswordCount, List<DashboardMapper.Activity> recentActions, List<String> modules,
                    Map<String, ModuleEntry.Summary> summaries) {}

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
        // 只调用实际装配且对本角色可见的提供器；停用后不触碰该模块的表。
        Map<String, ModuleEntry.Summary> summaries = new TreeMap<>();
        for (ModuleEntry module : modules) {
            if (module.visibleTo(actor)) {
                summaries.put(module.id(), module.summarize(actor, orgIds));
            }
        }
        return new Snapshot(orgIds.size(), counts.users(), counts.students(), counts.active(),
                pending, mapper.recent(actor.userId()), List.copyOf(summaries.keySet()), summaries);
    }
}
