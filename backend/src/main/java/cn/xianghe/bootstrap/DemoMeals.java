package cn.xianghe.bootstrap;

import cn.xianghe.common.DemoDatabase;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 只给本机城南院样本补空餐次。人工发布、已选餐食和既往日期一律不改。 */
@Component
@Order(20)
@EnableScheduling
public class DemoMeals implements ApplicationRunner {
    private record Dishes(String breakfast, String lunch, String dinner) {}
    private static final List<Dishes> WEEK = List.of(
        new Dishes("小米南瓜粥、鸡蛋|牛奶、花卷、苹果", "清蒸鲈鱼、菜心、米饭|菌菇炖鸡、冬瓜、杂粮饭", "番茄牛肉面、青菜|虾仁豆腐、山药粥"),
        new Dishes("红枣燕麦粥、奶黄包|豆浆、鸡蛋饼", "香菇滑鸡、芦笋、米饭|肉末蒸蛋、时蔬、玉米饭", "青菜肉馄饨、紫菜汤|莲藕肉片、米饭、冬瓜汤"),
        new Dishes("山药粥、鸡蛋、馒头|鲜奶、玉米饼、香蕉", "土豆炖牛肉、菠菜、米饭|清蒸鳕鱼、南瓜、小米饭", "香菇鸡丝面、菜心|番茄炒蛋、软饭、菌菇汤"),
        new Dishes("蔬菜瘦肉粥、花卷|豆浆、蒸红薯、鸡蛋", "冬瓜虾仁、青菜、米饭|胡萝卜炖鸡、豆腐、杂粮饭", "鲜肉水饺、青菜汤|鱼片粥、鸡蛋羹、馒头"),
        new Dishes("南瓜馒头、牛奶、鸡蛋|黑米粥、香菇菜包", "南瓜蒸排骨、白菜、米饭|芙蓉鸡片、西蓝花、杂粮饭", "青菜鸡蛋面、南瓜|肉末豆腐、米饭、萝卜汤"),
        new Dishes("莲子粥、豆沙包|鸡蛋面、青菜", "豌豆虾仁、冬瓜、杂粮饭|山药炖鸡、菜心、米饭", "三鲜馄饨、蒸南瓜|番茄鱼片、米饭、菜汤"),
        new Dishes("豆浆、葱花卷、鸡蛋|玉米粥、红薯、酸奶", "清炖牛腩、胡萝卜、米饭|香菇豆腐、鸡蛋羹、杂粮饭", "鸡汤面、青菜|南瓜粥、肉包、清炒时蔬")
    );

    private final JdbcTemplate db;
    private final boolean enabled;
    private volatile boolean ready;

    public DemoMeals(JdbcTemplate db, @Value("${xianghe.seed:}") String seed,
                     @Value("${spring.datasource.url}") String url) {
        this.db = db;
        this.enabled = !seed.isBlank() && DemoDatabase.from(url) == DemoDatabase.LOCAL;
    }

    @Override @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled || !Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM site s JOIN app_migration m ON m.code='v03-demo'
                              WHERE s.id=1 AND s.name='城南院')
                """, Boolean.class))) return;
        fill();
        ready = true;
    }

    // 多备一天跨午夜，页面仍只展示七天。休眠唤醒后重试，查询接口不写库。
    @Scheduled(fixedDelay=300000, initialDelay=300000)
    @Transactional
    public void replenish() {
        if (ready) fill();
    }

    private void fill() {
        LocalDate start = db.queryForObject("SELECT CURRENT_DATE()", LocalDate.class);
        if (db.queryForObject("""
                SELECT COUNT(*) FROM meal_menu WHERE site_id=1 AND meal_date>=? AND meal_date<?
                """, Integer.class, start, start.plusDays(8)) == 24) return;
        for (int i=0; i<8; i++) {
            LocalDate date = start.plusDays(i);
            Dishes dishes = WEEK.get(date.getDayOfWeek().getValue()-1);
            add(date, "BREAKFAST", dishes.breakfast());
            add(date, "LUNCH", dishes.lunch());
            add(date, "DINNER", dishes.dinner());
        }
    }

    private void add(LocalDate date, String slot, String pair) {
        String[] options = pair.split("[|]");
        db.update("""
            INSERT INTO meal_menu(site_id,meal_date,slot,first_dish,second_dish,published_by)
            VALUES(1,?,?,?,?,NULL) ON DUPLICATE KEY UPDATE id=id
            """, date, slot, options[0], options[1]);
    }
}
