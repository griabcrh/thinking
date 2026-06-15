package com.mindforge;

import com.mindforge.common.config.MindForgeProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * 思维锻造 MindForge 后端启动类（模块化单体）。
 * component-scan 覆盖全部 com.mindforge.* 模块；§5 配置由 MindForgeProperties 承载。
 */
@SpringBootApplication(scanBasePackages = "com.mindforge")
@EnableConfigurationProperties(MindForgeProperties.class)
public class MindForgeApplication {

    public static void main(String[] args) {
        SpringApplication.run(MindForgeApplication.class, args);
    }
}
