package edu.platform;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

// 默认只装配公共平台。业务模块从各自的条件配置进入，避免默认扫描绕过开关。
@SpringBootApplication(scanBasePackages = "edu.platform.core")
@MapperScan(basePackages = "edu.platform.core", annotationClass = Mapper.class)
public class PlatformApplication {
    public static void main(String[] args) {
        SpringApplication.run(PlatformApplication.class, args);
    }
}
