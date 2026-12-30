package cn.xianghe.care;

import java.util.List;
import java.time.LocalDateTime;
import java.time.LocalDate;
import org.apache.ibatis.annotations.*;

@Mapper
public interface CareMapper {
    record Record(long id, long stayId, long personId, String name, String bed, String kind,
                  LocalDateTime happenedAt, LocalDateTime recordedAt, String summary, String author,
                  long authorId, String internalNote, int revision, boolean pending, boolean canReview,
                  boolean canReport, String issue) {}
    record Change(String summary, LocalDateTime happenedAt, String kind, String reason,
                  LocalDateTime changedAt, String by, String internalNote, String issue) {}
    record Current(long id, long stayId, long authorId, int revision, boolean pending, boolean authorActive, LocalDateTime happenedAt) {}

    // 退住后原护理员已没有操作权。列表、角标和 CareService.mayInvestigate 使用相同条件。
    String SUPERVISOR_SCOPE = "(s.discharged_at IS NOT NULL OR c.author_id<>s.nurse_id OR NOT a.active)";

    @Select({"""
        SELECT c.id,s.id AS stay_id,s.person_id,p.name,CONCAT(r.room_no,'-',b.position_no) AS bed,
               c.kind,c.happened_at,c.recorded_at,c.summary,a.name AS author,c.author_id,
               c.internal_note,c.revision,c.pending,
        """,
        "(#{admin} AND c.pending AND " + SUPERVISOR_SCOPE + ") AS can_review,",
        "(#{admin} AND NOT c.pending AND " + SUPERVISOR_SCOPE + ") AS can_report,",
        """
               IF(#{admin},c.issue,NULL) AS issue
        FROM care_record c JOIN stay s ON s.id=c.stay_id AND s.site_id=c.site_id
        JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
        JOIN account a ON a.site_id=c.site_id AND a.id=c.author_id
        JOIN bed b ON b.site_id=s.site_id AND b.id=s.bed_id
        JOIN room r ON r.site_id=b.site_id AND r.id=b.room_id
        WHERE c.site_id=#{site} AND (#{nurse} IS NULL OR (s.nurse_id=#{nurse} AND s.discharged_at IS NULL))
          AND (#{stay} IS NULL OR c.stay_id=#{stay})
        ORDER BY c.happened_at DESC,c.id DESC
        """})
    List<Record> list(long site, Long nurse, Long stay, boolean admin);

    record Day(LocalDate date, long count) {}

    @Select("""
        SELECT DATE(happened_at) AS day_key, COUNT(*) AS occurrences
        FROM care_record
        WHERE site_id=#{site} AND happened_at>=#{start} AND happened_at<#{end}
        GROUP BY DATE(happened_at) ORDER BY day_key
        """)
    List<Day> dailyCounts(long site, LocalDateTime start, LocalDateTime end);

    // 待复核可早于图表区间，退住后的异议也需计入。与 list 的 can_review 保持同一口径。
    @Select("""
        SELECT COUNT(*) FROM care_record c
        JOIN stay s ON s.id=c.stay_id AND s.site_id=c.site_id
        JOIN account a ON a.site_id=c.site_id AND a.id=c.author_id
        WHERE c.site_id=#{site} AND c.pending AND
        """ + SUPERVISOR_SCOPE)
    long pendingReview(long site);

    @Select("""
        SELECT c.id,c.stay_id,c.author_id,c.revision,c.pending,a.active,c.happened_at
        FROM care_record c JOIN account a ON a.site_id=c.site_id AND a.id=c.author_id
        WHERE c.site_id=#{site} AND c.id=#{id} FOR UPDATE OF c
        """)
    Current lock(long site, long id);

    @Select("""
        SELECT h.summary,h.happened_at,h.kind,h.reason,h.changed_at,a.name,h.internal_note,h.issue
        FROM care_change h JOIN account a ON a.id=h.editor_id AND a.site_id=h.site_id
        WHERE h.site_id=#{site} AND h.record_id=#{id} ORDER BY h.id DESC
        """)
    List<Change> history(long site, long id);

    @Insert("""
        INSERT INTO care_record(site_id,stay_id,author_id,kind,happened_at,summary,internal_note)
        VALUES(#{site},#{stay},#{actor},#{kind},#{time},#{summary},#{internal})
        """)
    void add(long site, long stay, long actor, String kind, LocalDateTime time, String summary, String internal);

    @Select("SELECT LAST_INSERT_ID()")
    long lastId();

    @Insert("""
        INSERT INTO care_change(site_id,record_id,editor_id,kind,summary,internal_note,happened_at,issue,reason)
        SELECT site_id,id,#{actor},kind,summary,internal_note,happened_at,issue,#{reason}
        FROM care_record WHERE site_id=#{site} AND id=#{id}
        """)
    void snapshot(long site, long id, long actor, String reason);

    @Update("""
        UPDATE care_record SET kind=#{kind},happened_at=#{time},summary=#{summary},internal_note=#{internal},
          revision=revision+1,pending=FALSE,issue=NULL WHERE site_id=#{site} AND id=#{id}
        """)
    void correct(long site, long id, String kind, LocalDateTime time, String summary, String internal);

    @Update("UPDATE care_record SET pending=TRUE,issue=#{issue} WHERE site_id=#{site} AND id=#{id}")
    void request(long site, long id, String issue);
}
