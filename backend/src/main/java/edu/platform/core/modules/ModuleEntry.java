package edu.platform.core.modules;

import edu.platform.core.auth.Access;

/** 由拥有实际业务页面的模块提供；开关开启不代表模块已经交付，也不代表当前角色可以访问。 */
public interface ModuleEntry {
    String id();
    boolean visibleTo(Access actor);
}
