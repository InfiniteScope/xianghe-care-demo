package cn.xianghe.stay;

import cn.xianghe.auth.Actor;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface OutingMapper {
    record Resident(long stayId, String name, String bed) {}
    record View(long id, long stayId, String name, String bed, String reason, String companion,
                LocalDateTime plannedAt, LocalDateTime expectedAt, LocalDateTime leftAt,
                LocalDateTime returnedAt, String state, String note) {}
    record Current(String state, LocalDateTime expectedAt) {}

    String VISIBLE = """
        JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
        JOIN bed b ON b.site_id=s.site_id AND b.id=s.bed_id
        JOIN room r ON r.site_id=b.site_id AND r.id=b.room_id
        WHERE s.site_id=#{actor.siteId} AND s.discharged_at IS NULL
          AND (#{actor.role} IN ('desk','admin')
            OR (#{actor.role}='care' AND s.nurse_id=#{actor.id})
            OR (#{actor.role}='elder' AND s.person_id=#{actor.personId}))
        """;

    @Select("""
        SELECT s.id AS stay_id,p.name,CONCAT(r.room_no,'-',b.position_no) AS bed
        FROM stay s
        """ + VISIBLE + " ORDER BY r.floor,r.room_no,b.position_no")
    List<Resident> residents(@Param("actor") Actor actor);

    @Select("""
        SELECT o.id,s.id AS stay_id,p.name,CONCAT(r.room_no,'-',b.position_no) AS bed,
               o.reason,o.companion,o.planned_at,o.expected_at,o.left_at,o.returned_at,o.state,o.note
        FROM outing o JOIN stay s ON s.site_id=o.site_id AND s.id=o.stay_id
        """ + VISIBLE + " ORDER BY o.id DESC")
    List<View> list(@Param("actor") Actor actor);

    @Insert("""
        INSERT INTO outing(site_id,stay_id,reason,companion,planned_at,expected_at,requested_by)
        VALUES(#{actor.siteId},#{input.stayId},#{input.reason},#{input.companion},
               #{input.plannedAt},#{input.expectedAt},#{actor.id})
        """)
    void create(Actor actor, OutingService.Request input);

    @Select("SELECT LAST_INSERT_ID()")
    long lastId();

    @Select("SELECT stay_id FROM outing WHERE site_id=#{site} AND id=#{id}")
    Long stayId(long site, long id);

    @Select("SELECT state,expected_at FROM outing WHERE site_id=#{site} AND id=#{id} FOR UPDATE")
    Current lock(long site, long id);

    @Update("""
        <script>
        UPDATE outing SET state=#{next}, note=COALESCE(#{note},note),
        <choose>
          <when test="next == 'AWAY'">left_by=#{actor.id},left_at=#{now}</when>
          <when test="next == 'RETURNED'">returned_by=#{actor.id},returned_at=#{now}</when>
          <when test="next == 'CANCELLED'">cancelled_by=#{actor.id},cancelled_at=#{now}</when>
          <otherwise>reviewed_by=#{actor.id},reviewed_at=#{now}</otherwise>
        </choose>
        WHERE site_id=#{actor.siteId} AND id=#{id} AND state=#{previous}
        </script>
        """)
    int transition(Actor actor, long id, String previous, String next, LocalDateTime now, String note);
}
