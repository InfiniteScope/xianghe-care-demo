package cn.xianghe.stay;

import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface BedMapper {
    record View(long id, int floor, String room, String label, String state,
                Long stayId, Long personId, String personName, boolean away) {}

    @Select("""
        SELECT b.id,r.floor,r.room_no AS room,CONCAT(r.room_no,'-',b.position_no) AS label,
          IF(s.id IS NULL,'FREE','OCCUPIED') AS state,
          s.id AS stay_id,p.id AS person_id,p.name AS person_name,
          EXISTS(SELECT 1 FROM outing o WHERE o.site_id=b.site_id AND o.open_stay=s.id AND o.state='AWAY') AS away
        FROM bed b JOIN room r ON r.site_id=b.site_id AND r.id=b.room_id
        LEFT JOIN stay s ON s.site_id=b.site_id AND s.active_bed=b.id
        LEFT JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
        WHERE b.site_id=#{site} ORDER BY r.floor,r.room_no,b.position_no
        """)
    List<View> beds(long site);

    @Select("SELECT id FROM bed WHERE site_id=#{site} AND id=#{id} FOR UPDATE")
    Long lockId(long site, long id);


    @Select("SELECT COUNT(*) FROM stay WHERE site_id=#{site} AND active_bed=#{id}")
    int occupied(long site, long id);

    @Insert("INSERT INTO room(site_id,floor,room_no) VALUES(#{site},#{floor},#{room})")
    void addRoom(long site, int floor, String room);

    @Insert("INSERT INTO bed(site_id,room_id,position_no) VALUES(#{site},#{roomId},#{number})")
    void addBed(long site, long roomId, int number);

    @Select("SELECT LAST_INSERT_ID()")
    long lastId();
}
