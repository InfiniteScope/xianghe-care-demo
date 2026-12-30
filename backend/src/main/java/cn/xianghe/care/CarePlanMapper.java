package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface CarePlanMapper {
    record Entry(long stayId, String name, String bed, Long orderId, String code, String planName,
                 LocalDate startOn, LocalDate endOn, Integer priceFen, LocalDateTime createdAt, String action) {}
    record Latest(long id, String code, LocalDate startOn, LocalDate endOn) {}
    record Receipt(long stayId, String code, String action, long previousId) {}

    // 保留尚未开通套餐的在住长者。护理员能核对服务期，不接收个人订单的金额。
    @Select("""
        SELECT s.id AS stay_id,p.name,CONCAT(r.room_no,'-',b.position_no) AS bed,
               c.id AS order_id,c.code,c.plan_name,c.start_on,c.end_on,
               IF(#{actor.role}='care',NULL,c.price_fen) AS price_fen,c.created_at,c.action
        FROM stay s
        JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
        JOIN bed b ON b.site_id=s.site_id AND b.id=s.bed_id
        JOIN room r ON r.site_id=b.site_id AND r.id=b.room_id
        LEFT JOIN care_plan_period c ON c.site_id=s.site_id AND c.stay_id=s.id
        WHERE s.site_id=#{actor.siteId} AND s.discharged_at IS NULL
          AND (#{actor.role}='admin'
            OR (#{actor.role}='care' AND s.nurse_id=#{actor.id})
            OR (#{actor.role}='elder' AND s.person_id=#{actor.personId}))
        ORDER BY r.floor,r.room_no,b.position_no,c.id DESC
        """)
    List<Entry> entries(@Param("actor") Actor actor);

    @Select("""
        SELECT stay_id,code,action,previous_id FROM care_plan_period
        WHERE site_id=#{site} AND ordered_by=#{account} AND request_id=#{request}
        """)
    Receipt receipt(long site, long account, String request);

    @Select("""
        SELECT id,code,start_on,end_on FROM care_plan_period
        WHERE site_id=#{site} AND stay_id=#{stay} ORDER BY id DESC LIMIT 1
        """)
    Latest latest(long site, long stay);

    @Insert("""
        INSERT INTO care_plan_period(site_id,stay_id,ordered_by,request_id,previous_id,action,
                                     code,plan_name,price_fen,start_on,end_on,created_at)
        VALUES(#{actor.siteId},#{receipt.stayId},#{actor.id},#{request},#{receipt.previousId},#{receipt.action},
               #{plan.code},#{plan.name},#{plan.priceFen},#{start},#{end},#{now})
        """)
    void append(Actor actor, Receipt receipt, String request, CarePlanService.Plan plan,
                LocalDate start, LocalDate end, LocalDateTime now);
}
