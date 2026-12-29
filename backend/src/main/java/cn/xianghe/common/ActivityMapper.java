package cn.xianghe.common;

import cn.xianghe.auth.Actor;
import org.apache.ibatis.annotations.*;
import java.util.List;
import java.time.LocalDateTime;

@Mapper
public interface ActivityMapper {
    record Activity(long id, String actor, String action, String detail, LocalDateTime createdAt) {}

    @Insert("""
        INSERT INTO audit(site_id,actor_id,action,detail)
        VALUES(#{actor.siteId},#{actor.id},#{action},IF(#{actor.testMode},CONCAT('[tester] ',#{detail}),#{detail}))
        """)
    void log(Actor actor, String action, String detail);

    @Select("""
        SELECT l.id,a.name AS actor,l.action,l.detail,l.created_at
        FROM audit l JOIN account a ON a.site_id=l.site_id AND a.id=l.actor_id
        WHERE l.site_id=#{site} ORDER BY l.id DESC LIMIT 300
        """)
    List<Activity> recent(long site);
}
