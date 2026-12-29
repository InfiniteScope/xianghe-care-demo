package cn.xianghe.bootstrap;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 表结构完成后执行一次。标记与数据同事务提交，避免重启时恢复撤销的授权。 */
@Component
@Order(10)
public class IdentityUpgrade implements ApplicationRunner {
    private final JdbcTemplate db;
    private final String extra;
    private final boolean demo;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public IdentityUpgrade(JdbcTemplate db, @Value("${xianghe.demo-extra:}") String extra,
                           @Value("${xianghe.seed:}") String seed, @Value("${server.address}") String bind,
                           @Value("${spring.datasource.url}") String url) {
        this.db = db;
        this.extra = extra;
        this.demo = !seed.isBlank() && !extra.isBlank() && "127.0.0.1".equals(bind)
                && url.startsWith("jdbc:mysql://127.0.0.1:");
    }

    @Override @Transactional(rollbackFor=Exception.class)
    public void run(ApplicationArguments args) throws IOException {
        if (db.queryForObject("SELECT COUNT(*) FROM site",Integer.class)==0) return;
        if (db.update("INSERT IGNORE INTO app_migration(code) VALUES('v03-identities')")==1) {
            db.update("""
                INSERT INTO staff_assignment(site_id,account_id,role,supervisor)
                SELECT site_id,id,role,supervisor FROM account WHERE role IN ('admin','care','desk')
                """);
            db.update("""
                INSERT INTO family_relationship(site_id,account_id,person_id,kinship)
                SELECT site_id,id,person_id,'家属' FROM account WHERE role='family' AND person_id IS NOT NULL
                """);
            // 旧版没有逐人签署的依据，仅迁移已知的原始虚构配对。其他旧共享待重新核验。
            db.update("""
                INSERT INTO stay_authorization(site_id,stay_id,account_id,scope,basis)
                SELECT s.site_id,s.id,a.id,'CARE','原演示授权'
                FROM account a JOIN stay s ON s.site_id=a.site_id AND s.person_id=a.person_id
                JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
                WHERE a.id=13 AND a.site_id=1 AND a.username='family' AND a.role='family' AND a.active
                  AND p.document_no='SIM-17' AND s.id=17 AND s.shared AND s.discharged_at IS NULL
                  AND s.contact_name=a.name AND a.name='苏婉'
                """);
            db.update("UPDATE account SET person_id=NULL WHERE role='family' AND person_id IS NOT NULL");
            db.update("UPDATE stay SET shared=FALSE WHERE shared");
        }
        if (!demo || db.queryForObject("""
                SELECT COUNT(*) FROM site s JOIN account a ON a.site_id=s.id WHERE s.id=1
                AND s.name='城南院' AND a.id=11 AND a.username='admin'
                """,Integer.class)!=1) return;
        if (db.update("INSERT IGNORE INTO app_migration(code) VALUES('v03-demo')")==1) fillDemo();
    }

    record Sample(long id,long stay,String name,String contact) {}
    private void fillDemo() throws IOException {
        var rows = db.query("""
            SELECT p.id,s.id,p.name,s.contact_name FROM person p JOIN stay s ON s.site_id=p.site_id
              AND s.active_person=p.id WHERE p.site_id=1 AND p.document_no LIKE 'SIM-%' ORDER BY p.id
            """,(rs,i)->new Sample(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getString(4)));
        var passwords = new Properties();
        // 仅在首批虚构入住单中选择演示家庭。P0001 已退住时保留其历史，改选下一组。
        var parents = demoParents(rows);
        Long sharedFamily = null;
        for (Sample row : rows) {
            String suffix = "%04d".formatted(row.id());
            if (db.queryForObject("SELECT COUNT(*) FROM account WHERE site_id=1 AND role='elder' AND person_id=?",
                    Integer.class,row.id())==0) {
                create(passwords, "elder"+suffix,row.name(),"elder",row.id());
            }
            if (db.queryForObject("SELECT COUNT(*) FROM family_relationship WHERE site_id=1 AND person_id=?",
                    Integer.class,row.id())>0) continue;
            long user = create(passwords,"family"+suffix,row.contact(),"family",null);
            String scope = switch ((int)(row.id()%3)) { case 1 -> "CARE"; case 2 -> "PROFILE"; default -> null; };
            link(user,row, row.id()%2==0 ? "儿子" : "女儿",scope);
            if (parents.contains(row.id()) && sharedFamily==null) {
                sharedFamily = user;
                link(create(passwords,"family-extra","周予安","family",null),row,"儿子","PROFILE");
            } else if (parents.contains(row.id())) link(sharedFamily,row,"女儿","CARE");
        }
        if (passwords.isEmpty()) return;
        Path target = Path.of(extra).toAbsolutePath();
        Files.createDirectories(target.getParent());
        if (Files.exists(target)) throw new IOException("模拟账号输出文件已存在，请为新模拟库指定独立的 XH_DEMO_EXTRA");
        Path temp = Files.createTempFile(target.getParent(),"demo-", ".tmp");
        try {
            if (Files.getFileStore(temp).supportsFileAttributeView("posix"))
                Files.setPosixFilePermissions(temp,PosixFilePermissions.fromString("rw-------"));
            try (var out=Files.newOutputStream(temp)) { passwords.store(out,"Local simulated identities only"); }
            Files.move(temp,target);
        } finally { Files.deleteIfExists(temp); }
    }

    static List<Long> demoParents(List<Sample> rows) {
        var ids = rows.stream().filter(s -> s.id()==s.stay() && s.id()<=62 && s.id()!=17)
                .map(Sample::id).collect(java.util.stream.Collectors.toSet());
        return ids.stream().filter(id -> id%3==1 && ids.contains(id+1)).min(Long::compare)
                .map(id -> List.of(id,id+1)).orElseGet(List::of);
    }

    private long create(Properties passwords,String username,String name,String role,Long person) {
        byte[] bytes = new byte[18];
        random.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        passwords.setProperty(username,secret);
        db.update("""
            INSERT INTO account(site_id,username,password_hash,name,role,person_id)
            VALUES(1,?,?,?,?,?)
            """,username,encoder.encode(secret),name,role,person);
        return db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
    }

    private void link(long user,Sample row,String kinship,String scope) {
        db.update("INSERT INTO family_relationship(site_id,person_id,account_id,kinship) VALUES(1,?,?,?)",
                row.id(),user,kinship);
        if (scope!=null) db.update("""
            INSERT INTO stay_authorization(site_id,stay_id,account_id,scope,basis)
            VALUES(1,?,?,?,'虚构场景')
            """,row.stay(),user,scope);
    }
}
