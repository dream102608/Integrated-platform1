package edu.platform.core.modules;

import edu.platform.core.auth.Access;
import java.math.BigDecimal;
import java.util.List;

/** 由拥有实际业务页面的模块提供；开关开启不代表模块已经交付，也不代表当前角色可以访问。 */
public interface ModuleEntry {
    String id();
    boolean visibleTo(Access actor);

    /**
     * 工作台只提供本次授权的组织范围，各业务模块独立判断哪些记录仍然有效。
     * 工作人员没有个人学时指标，用 null 区分“无此指标”和“已有指标但数值为零”。
     */
    Summary summarize(Access actor, List<Long> orgIds);

    record Summary(long pending, BigDecimal validHours, Long certificates) {
        public static Summary staff(long pending) {
            return new Summary(pending, null, null);
        }
    }
}
