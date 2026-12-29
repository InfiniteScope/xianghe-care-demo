package cn.xianghe.bootstrap;

import cn.xianghe.auth.DemoAccounts;
import org.springframework.boot.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.io.IOException;

@Component
@org.springframework.core.annotation.Order(0)
public class DemoLoader implements ApplicationRunner {
    private static final String[] NAMES = ("陈桂芳 周建民 魏淑华 李文松 徐秀琴 杨春华 孙德荣 刘素兰 " +
            "何长青 吴晓英 王志明 孔玉珍 马明芳 许文斌 汪秋霞 周知远 林淑兰 赵松年 杜小娟 沈春玲 " +
            "张国平 高碧芬 谢海生 邓婉君 许长林 黄清芬 韩大成 秦文静 任光耀 赵桂珍 张勇 顾淑琴 胡兰芳 " +
            "叶青 施春梅 孙小华 黄友文 苏秀珍 吴兰英 罗明华 方少萍 马蓉 孙立远 蒋怡 徐静秋 " +
            "韩素华 孙凤琴 朱美琴 刘建宁 高静 杜春祥 陈志新 许文秀 沈玉秋 黄近山 郑云波 " +
            "莫清莲 叶国风 袁月琴 章学文 陈秀芝 王秋平").split(" ");
    private static final Set<String> VACANT = Set.of("102-2","105-1","109-1","111-2","202-1",
            "207-2","210-2","302-1","304-2","312-1");
    private final JdbcTemplate db;
    private final String file;

    public DemoLoader(JdbcTemplate db, @Value("${xianghe.seed}") String file) {
        this.db = db;
        this.file = file;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) throws IOException {
        if (file.isBlank() || db.queryForObject("SELECT COUNT(*) FROM site", Long.class) > 0) return;
        Properties keys = new Properties();
        try (var input = Files.newInputStream(Path.of(file))) { keys.load(input); }
        db.update("INSERT INTO site(id,name,phone) VALUES(1,'城南院','010-0000-0000')");
        for (int i=1; i<=NAMES.length; i++) {
            String gender = i==17 || i%3!=0 ? "女" : "男";
            String level = i==17 ? "半自理" : List.of("自理","半自理","失能").get(i%3);
            db.update("INSERT INTO person(id,site_id,name,gender,age,level,document_no) VALUES(?,1,?,?,?,?,?)",
                    i,NAMES[i-1],gender,i==17 ? 76 : 66 + i*7%26,level,"SIM-"+i);
        }
        accounts(keys);
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
        int nextPerson = 1;
        for (int floor=1; floor<=3; floor++) {
            for (int n=1;n<=12;n++) {
                int room = floor*100+n;
                db.update("INSERT INTO room(id,site_id,floor,room_no) VALUES(?,1,?,?)",room,floor,""+room);
                for (int pos=1;pos<=2;pos++) {
                    int bed = room*10+pos;
                    db.update("INSERT INTO bed(id,site_id,room_id,position_no) VALUES(?,1,?,?)",bed,room,pos);
                    if (VACANT.contains(room+"-"+pos)) continue;
                    if (nextPerson == 17) nextPerson++;
                    // 让林淑兰与交互原型一样住在 206-1。
                    int resident = room==206 && pos==1 ? 17 : nextPerson++;
                    int nurse = resident==17 ? 3 : 3+resident%8;
                    db.update("""
                        INSERT INTO stay(id,site_id,person_id,bed_id,nurse_id,admitted_by,admitted_at,shared,
                            contact_name,contact_phone,admission_age,admission_level)
                        SELECT ?,1,id,?,?,1,?,?,?,?,age,level FROM person WHERE site_id=1 AND id=?
                        """,resident,bed,nurse,now.minusDays(68+resident),resident==17,
                            resident==17 ? "苏婉" : "模拟家属"+resident, "000%08d".formatted(resident),resident);
                    seedCare(resident,nurse,now);
                }
            }
        }
        db.update("INSERT INTO audit(site_id,actor_id,action,detail) VALUES(1,11,'初始化','导入城南院模拟资料')");
    }

    private void accounts(Properties keys) {
        var bcrypt = new BCryptPasswordEncoder();
        var users = DemoAccounts.USERS;
        String[] names = "刘芳 陈欣 张晓梅 王敏 郑静 曾燕 李娟 杜文静 阮风 吴晓丹 王明远 林淑兰 苏婉".split(" ");
        for (int i=0;i<users.size();i++) {
            String secret = keys.getProperty(users.get(i));
            if (secret == null || secret.length()<10) throw new IllegalArgumentException("请检查本机演示账号文件");
            db.update("""
                INSERT INTO account(id,site_id,username,password_hash,name,role,person_id,supervisor)
                VALUES(?,1,?,?,?,?,?,?)
                """,i+1,users.get(i),bcrypt.encode(secret),names[i],DemoAccounts.role(users.get(i)),i>=11 ? 17 : null,users.get(i).equals("admin"));
        }
    }

    private void seedCare(int resident, int nurse, LocalDateTime now) {
        String[] kinds = {"晨间照料","陪同散步","协助用餐","午休照护","补充饮水","休闲陪伴"};
        String[] times = {"07:40","09:20","11:45","13:30","15:00","16:40"};
        String[] notes = {"协助洗漱，整理了床铺和窗边的小桌。","沿庭院慢慢走了一圈，在桂花树旁歇了歇。",
                "协助午餐，饭后一起整理了餐具。","拉好窗帘，陪伴安静午休。","备好温水放在手边，提醒少量多次饮用。","一起翻看了旧相册，聊起年轻时的故事。"};
        for (int day=0;day<(resident==17 ? 10 : 7);day++) {
            int count = resident==17 ? 6 : (resident+day)%4;
            for (int j=0;j<count;j++) {
                int kind = resident==17 ? j : (j+resident)%6;
                var time = now.toLocalDate().minusDays(day).atTime(LocalTime.parse(times[kind]));
                if (time.isAfter(now)) continue;
                String internal = resident==17 && kind==1 ? "院内交接：下次散步带上遮阳帽" : "";
                db.update("""
                    INSERT INTO care_record(site_id,stay_id,author_id,kind,summary,internal_note,happened_at,recorded_at)
                    VALUES(1,?,?,?,?,?,?,?)
                    """,resident,nurse,kinds[kind],notes[kind],internal,time,time);
            }
        }
    }
}
