package cn.xianghe.care;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PreferenceMapper {
    record Assignment(long personId, long nurseId, LocalDateTime dischargedAt) {}
    record Preference(long stayId, String favorites, String avoidances, String interests,
                      String habits, int revision, LocalDateTime updatedAt) {}

    String ASSIGNMENT = """
        SELECT person_id,nurse_id,discharged_at FROM stay WHERE site_id=#{site} AND id=#{stay}
        """;

    @Select(ASSIGNMENT)
    Assignment assignment(long site, long stay);

    @Select(ASSIGNMENT + " FOR UPDATE")
    Assignment lockAssignment(long site, long stay);

    @Select("""
        SELECT stay_id,favorites,avoidances,interests,habits,revision,updated_at
        FROM stay_preference WHERE site_id=#{site} AND stay_id=#{stay}
        """)
    Preference find(long site, long stay);

    @Insert("""
        INSERT INTO stay_preference(site_id,stay_id,favorites,avoidances,interests,habits,revision)
        VALUES(#{site},#{stay},#{edit.favorites},#{edit.avoidances},#{edit.interests},#{edit.habits},1)
        """)
    void create(long site, long stay, PreferenceService.Edit edit);

    @Update("""
        UPDATE stay_preference SET favorites=#{edit.favorites},avoidances=#{edit.avoidances},
            interests=#{edit.interests},habits=#{edit.habits},revision=revision+1,updated_at=NOW()
        WHERE site_id=#{site} AND stay_id=#{stay} AND revision=#{edit.revision}
        """)
    int update(long site, long stay, PreferenceService.Edit edit);
}
