package cn.xianghe.bootstrap;

import cn.xianghe.common.DemoDatabase;
import java.util.List;
import java.util.Properties;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
class DatabaseGuard {
    // 必须早于 DataSource、Spring SQL 初始化和所有 ApplicationRunner。
    @Bean
    static BeanFactoryPostProcessor checkDatabaseBeforeInitialization(Environment environment) {
        return factory -> validate(Binder.get(environment));
    }

    static void validate(Binder settings) {
        var database = DemoDatabase.from(settings.bind("spring.datasource.url", String.class).orElse(""));
        if (database == DemoDatabase.UNKNOWN)
            throw new IllegalStateException("拒绝启动。请核对本机 MySQL 地址、端口和 DB_NAME，0.5 本机演示库为 xianghe_v05");
        // 连接池的二次绑定可覆盖已检查的 URL 或切换默认库。
        for (String key : List.of("jndi-name", "type", "driver-class-name", "hikari.jdbc-url",
                "hikari.catalog", "hikari.schema", "hikari.data-source-class-name", "hikari.data-source-jndi",
                "hikari.driver-class-name", "hikari.connection-init-sql", "hikari.connection-test-query")) {
            if (settings.bind("spring.datasource." + key, String.class).isBound())
                throw new IllegalStateException("拒绝启动。模拟环境禁止覆盖数据源配置 " + key);
        }
        if (settings.bind("spring.datasource.hikari.data-source-properties", Properties.class).isBound())
            throw new IllegalStateException("拒绝启动。模拟环境禁止覆盖 JDBC 连接属性");
        if (!"127.0.0.1".equals(settings.bind("server.address", String.class).orElse("")))
            throw new IllegalStateException("拒绝启动。应用只允许绑定本机回环地址 127.0.0.1");
        int port = settings.bind("server.port", Integer.class).orElse(-1);
        if (port < 1 || port > 65535 || (database == DemoDatabase.TEST) != (port == 18080 || port == 18081))
            throw new IllegalStateException("拒绝启动。18080、18081 仅供 xianghe_test 使用，测试库必须使用这两个端口之一");
        String host = settings.bind("xianghe.trial-host", String.class).orElse("");
        if (database == DemoDatabase.TRIAL) {
            if (!DemoDatabase.validTrialHost(host)
                    || !settings.bind("server.servlet.session.cookie.secure", Boolean.class).orElse(false)
                    || !settings.bind("xianghe.seed", String.class).orElse("").isBlank()
                    || !settings.bind("xianghe.demo-extra", String.class).orElse("").isBlank())
                throw new IllegalStateException("拒绝启动。共享试用库须指定站点域名、启用安全 Cookie 并移除样本导入配置");
        } else if (!host.isBlank()) {
            throw new IllegalStateException("拒绝启动。共享试用站须使用独立的 xianghe_trial_v050 模拟库");
        }
    }
}
