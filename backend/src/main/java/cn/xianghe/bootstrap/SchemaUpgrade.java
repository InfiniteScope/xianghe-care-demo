package cn.xianghe.bootstrap;

import org.springframework.boot.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// 仅支持单个应用停机升级。MySQL DDL 会隐式提交，按列检测可从中断处继续。
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SchemaUpgrade implements ApplicationRunner {
    private final JdbcTemplate db;
    public SchemaUpgrade(JdbcTemplate db) { this.db = db; }

    private String nullable(String table, String column) {
        return db.queryForList("""
            SELECT is_nullable FROM information_schema.columns
            WHERE table_schema=DATABASE() AND table_name=? AND column_name=?
            """, String.class, table, column).stream().findFirst().orElse(null);
    }

    // 所有标识符和类型均来自以下常量，禁止接受请求参数。
    private void add(String table, String column, String type) {
        if (nullable(table, column) == null) {
            db.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
        }
    }

    @Override public void run(ApplicationArguments args) {
        add("person","document_no","VARCHAR(28)");
        if ("YES".equals(nullable("person","document_no"))) {
            db.update("UPDATE person SET document_no=CONCAT('SIM-',id) WHERE document_no IS NULL");
            db.execute("""
                ALTER TABLE person MODIFY document_no VARCHAR(28) NOT NULL,
                ADD UNIQUE KEY uq_person_document(site_id,document_no)
                """);
        }
        add("family_relationship","access_version","BIGINT NOT NULL DEFAULT 0");
        add("account","activated","BOOLEAN NOT NULL DEFAULT TRUE");
        add("account","reset_pending","BOOLEAN NOT NULL DEFAULT FALSE");
        add("account","last_login_at","DATETIME");
        add("account","supervisor","BOOLEAN");
        if ("YES".equals(nullable("account","supervisor"))) {
            // 只为原版内置演示账号初始化授权。后续启动绝不恢复已撤销的权限。
            db.update("""
                UPDATE account SET supervisor=(site_id=1 AND id=11 AND username='admin' AND role='admin')
                WHERE supervisor IS NULL
                """);
            db.execute("ALTER TABLE account MODIFY supervisor BOOLEAN NOT NULL DEFAULT FALSE");
        }
        add("stay","contact_name","VARCHAR(40)");
        add("stay","contact_phone","VARCHAR(15)");
        add("stay","admission_age","INT");
        add("stay","admission_level","VARCHAR(8)");
        add("stay","moved_out_on","DATE");
        if ("YES".equals(nullable("stay","contact_name"))) {
            db.update("""
                UPDATE stay s JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
                LEFT JOIN account a ON a.site_id=s.site_id AND a.person_id=p.id AND a.role='family'
                SET s.contact_name=COALESCE(a.name,CONCAT('模拟家属',p.id)),
                    s.contact_phone=CONCAT('000',LPAD(MOD(p.id,100000000),8,'0')),
                    s.admission_age=p.age,s.admission_level=p.level,s.moved_out_on=DATE(s.discharged_at)
                WHERE s.contact_name IS NULL
                """);
            db.execute("""
                ALTER TABLE stay MODIFY contact_name VARCHAR(40) NOT NULL,
                  MODIFY contact_phone VARCHAR(15) NOT NULL, MODIFY admission_age INT NOT NULL,
                  MODIFY admission_level VARCHAR(8) NOT NULL
                """);
        }
        // 无发布人仅用于本机演示例餐。已有院方菜单的发布人及外键保留。
        if ("NO".equals(nullable("meal_menu","published_by"))) {
            db.execute("ALTER TABLE meal_menu MODIFY published_by BIGINT NULL");
        }
        add("care_record","issue","VARCHAR(200)");
        // 0.4 历史记录保持 NULL，不伪造请求号。重启时分别检查列与唯一索引。
        add("care_record","request_id","CHAR(36) CHARACTER SET ascii");
        add("care_record","request_fingerprint","CHAR(64) CHARACTER SET ascii");
        if (db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema=DATABASE() AND table_name='care_record'
                AND index_name='uq_care_request' AND non_unique=0
                """, Integer.class) == 0) {
            db.execute("ALTER TABLE care_record ADD UNIQUE KEY uq_care_request(site_id,author_id,request_id)");
        }
        add("care_change","issue","VARCHAR(200)");
        // 旧 bed.hold_* 仅保留作历史兼容，本版从不读写。
    }
}
