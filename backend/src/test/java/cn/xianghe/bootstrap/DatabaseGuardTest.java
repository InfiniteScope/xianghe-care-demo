package cn.xianghe.bootstrap;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseGuardTest {
    private MockEnvironment config(String database, int port) throws IOException {
        var env = new MockEnvironment().withProperty("DB_NAME", database).withProperty("APP_PORT", "" + port);
        var yaml = new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"));
        yaml.forEach(env.getPropertySources()::addLast);
        return env;
    }

    private void reject(MockEnvironment env) {
        assertThrows(IllegalStateException.class, () -> DatabaseGuard.validate(Binder.get(env)));
    }

    @Test void localAndTestDatabasesHaveSeparatePorts() throws IOException {
        for (int port : new int[]{8080, 18088, 18089}) {
            DatabaseGuard.validate(Binder.get(config("xianghe_v05", port)));
            reject(config("xianghe_test", port));
        }
        for (int port : new int[]{18080, 18081}) {
            DatabaseGuard.validate(Binder.get(config("xianghe_test", port)));
            reject(config("xianghe_v05", port));
        }
    }

    @Test void rejectsLegacyAndAmbiguousConnections() throws IOException {
        for (String db : new String[]{"", "xianghe", "xianghe_v04", "xianghe_trial_v040", "xianghe_v05/other",
                "xianghe_v05?useUnicode=true", "xianghe_v05_backup"}) {
            reject(config(db, 18089));
        }
        reject(config("xianghe_v05", 18089).withProperty("APP_BIND", "0.0.0.0"));
        reject(config("xianghe_v05", 18089).withProperty("DB_HOST", "db.example.test"));
        reject(config("xianghe_v05", 18089).withProperty("DB_PORT", "99999"));
        reject(config("xianghe_v05", 18089).withProperty("XH_TRIAL_HOST", "care.example.test"));
        for (String override : new String[]{"hikari.jdbc-url", "hikari.jdbcUrl", "hikari.catalog", "hikari.schema",
                "hikari.connection-init-sql", "hikari.data-source-properties.databaseName", "jndi-name"}) {
            reject(config("xianghe_v05", 18089).withProperty("spring.datasource." + override, "unexpected"));
        }
    }

    @Test void trialRequiresHttpsProxyAndForbidsDemoImport() throws IOException {
        var trial = config("xianghe_trial_v050", 8080);
        reject(trial);
        trial.withProperty("XH_TRIAL_HOST", "care.example.test");
        reject(trial);
        trial.withProperty("server.servlet.session.cookie.secure", "true");
        DatabaseGuard.validate(Binder.get(trial));
        reject(trial.withProperty("XH_DEMO_USERS", "samples"));
        reject(trial.withProperty("XH_DEMO_USERS", "").withProperty("XH_DEMO_EXTRA", "samples"));
    }

    @Test void effectiveUrlIsCheckedBeforeAnyDataSourceCanStart() throws IOException {
        var env = config("xianghe_v05", 18089);
        env.withProperty("spring.datasource.url", config("xianghe_v04", 18087).getProperty("spring.datasource.url"));
        var initialized = new AtomicBoolean();
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(env);
            context.register(DatabaseGuard.class);
            context.registerBean("dataSource", Object.class, () -> {
                initialized.set(true);
                return new Object();
            });
            var error = assertThrows(IllegalStateException.class, context::refresh);
            assertTrue(error.getMessage().contains("DB_NAME"));
            assertFalse(initialized.get());
        }
    }
}
