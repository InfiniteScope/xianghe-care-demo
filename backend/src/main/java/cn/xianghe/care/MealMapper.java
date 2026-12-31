package cn.xianghe.care;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface MealMapper {
    record MenuRow(long id, LocalDate date, String slot, String first, String second, boolean sample) {}
    record Portions(long menuId, long firstCount, long secondCount) {}
    record Resident(long stayId, String name, String bed) {}
    record Selection(long stayId, long menuId, String choice) {}

    @Select("""
        SELECT id,meal_date,slot,first_dish,second_dish,published_by IS NULL AS sample FROM meal_menu
        WHERE site_id=#{site} AND meal_date>=#{start} AND meal_date<#{end}
        ORDER BY meal_date,FIELD(slot,'BREAKFAST','LUNCH','DINNER')
        """)
    List<MenuRow> menus(long site, LocalDate start, LocalDate end);

    // 仅院方统计。退住后原订单留存，但不会进入当次备餐数。
    @Select("""
        SELECT o.menu_id, SUM(s.discharged_at IS NULL AND o.choice='FIRST') AS first_count,
               SUM(s.discharged_at IS NULL AND o.choice='SECOND') AS second_count
        FROM meal_menu m JOIN meal_order o ON o.site_id=m.site_id AND o.menu_id=m.id
        JOIN stay s ON s.site_id=o.site_id AND s.id=o.stay_id
        WHERE m.site_id=#{site} AND m.meal_date>=#{start} AND m.meal_date<#{end}
        GROUP BY o.menu_id
        """)
    List<Portions> counts(long site, LocalDate start, LocalDate end);

    // 两个筛选参数由服务端按身份择一提供，均为空时不返回任何住户。
    String VISIBLE = """
        WHERE s.site_id=#{site} AND s.discharged_at IS NULL
          AND (s.nurse_id=#{nurse} OR s.person_id=#{person})
        """;

    @Select("""
        SELECT s.id AS stay_id,p.name,CONCAT(r.room_no,'-',b.position_no) AS bed
        FROM stay s JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
        JOIN bed b ON b.site_id=s.site_id AND b.id=s.bed_id
        JOIN room r ON r.site_id=b.site_id AND r.id=b.room_id
        """ + VISIBLE + " ORDER BY r.floor,r.room_no,b.position_no")
    List<Resident> residents(long site, Long nurse, Long person);

    @Select("""
        SELECT o.stay_id,o.menu_id,o.choice FROM meal_order o
        JOIN stay s ON s.site_id=o.site_id AND s.id=o.stay_id
        JOIN meal_menu m ON m.site_id=o.site_id AND m.id=o.menu_id
        """ + VISIBLE + """
          AND m.meal_date>=#{start} AND m.meal_date<#{end}
        ORDER BY o.stay_id,o.menu_id
        """)
    List<Selection> orders(long site, Long nurse, Long person, LocalDate start, LocalDate end);

    @Insert("""
        INSERT INTO meal_menu(site_id,meal_date,slot,first_dish,second_dish,published_by)
        VALUES(#{site},#{date},#{slot},#{first},#{second},#{actor})
        """)
    void publish(long site, LocalDate date, String slot, String first, String second, long actor);

    @Select("""
        SELECT id,meal_date,slot,first_dish,second_dish,published_by IS NULL AS sample FROM meal_menu
        WHERE site_id=#{site} AND id=#{menu} FOR SHARE
        """)
    MenuRow lockMenu(long site, long menu);

    @Select("""
        SELECT id,meal_date,slot,first_dish,second_dish,published_by IS NULL AS sample FROM meal_menu
        WHERE site_id=#{site} AND id=#{menu} FOR UPDATE
        """)
    MenuRow lockForPublication(long site, long menu);

    // 必须包含退住者的历史订单，不能只按在住备餐份数判断。
    @Select("SELECT EXISTS(SELECT 1 FROM meal_order WHERE site_id=#{site} AND menu_id=#{menu})")
    boolean hasOrders(long site, long menu);

    @Update("""
        UPDATE meal_menu SET first_dish=#{first},second_dish=#{second},
          published_by=#{actor},published_at=NOW()
        WHERE site_id=#{site} AND id=#{menu} AND published_by IS NULL
        """)
    int replaceSample(long site, long menu, String first, String second, long actor);

    @Select("""
        SELECT choice FROM meal_order WHERE site_id=#{site} AND stay_id=#{stay} AND menu_id=#{menu}
        FOR UPDATE
        """)
    String lockChoice(long site, long stay, long menu);

    @Insert("""
        INSERT INTO meal_order(site_id,stay_id,menu_id,choice,updated_by)
        VALUES(#{site},#{stay},#{menu},#{choice},#{actor})
        """)
    void place(long site, long stay, long menu, String choice, long actor);

    @Update("""
        UPDATE meal_order SET choice=#{choice},updated_by=#{actor},updated_at=NOW()
        WHERE site_id=#{site} AND stay_id=#{stay} AND menu_id=#{menu}
        """)
    void change(long site, long stay, long menu, String choice, long actor);

    @Delete("DELETE FROM meal_order WHERE site_id=#{site} AND stay_id=#{stay} AND menu_id=#{menu}")
    void cancel(long site, long stay, long menu);
}
