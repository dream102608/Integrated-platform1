package edu.platform.core.modules;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * 业务代码与 Mapper 必须同时受开关控制。包名使用字符串，不引用业务实体，
 * 删除整个方向模块后公共平台仍能编译。关闭开关不会执行任何数据清理。
 */
@Configuration(proxyBeanMethods = false)
public class ModuleConfig {
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "modules.practice.enabled", havingValue = "true", matchIfMissing = true)
    @ComponentScan("edu.platform.modules.practice")
    @MapperScan(basePackages = "edu.platform.modules.practice", annotationClass = Mapper.class)
    static class Practice {}

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "modules.course.enabled", havingValue = "true", matchIfMissing = true)
    @ComponentScan("edu.platform.modules.course")
    @MapperScan(basePackages = "edu.platform.modules.course", annotationClass = Mapper.class)
    static class Course {}

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "modules.resource.enabled", havingValue = "true", matchIfMissing = true)
    @ComponentScan("edu.platform.modules.resource")
    @MapperScan(basePackages = "edu.platform.modules.resource", annotationClass = Mapper.class)
    static class Resource {}
}
