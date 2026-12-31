package cn.xianghe.stay;

import java.time.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface StayMapper {
    record Link(long id, long personId, long nurseId, LocalDateTime admittedAt, LocalDateTime dischargedAt,
                boolean shared, String name, String bed, LocalDate movedOutOn, String documentNo,
                String contactName, String contactPhone) {}
    record Identity(long id, String name, String gender) {}

    String DETAILS = """
        SELECT s.id,p.id AS person_id,p.name,s.admission_age AS age,p.gender,s.admission_level AS level,b.id AS bed_id,
            CONCAT(r.room_no,'-',b.position_no) AS bed,s.nurse_id,n.name AS nurse,
            s.admitted_at,s.discharged_at,a.name AS admitted_by,d.name AS discharged_by,
            NULL AS family_name,EXISTS(SELECT 1 FROM stay_authorization g
                WHERE g.site_id=s.site_id AND g.stay_id=s.id AND g.revoked_at IS NULL) AS shared,
            (SELECT COUNT(*) FROM care_record c WHERE c.site_id=s.site_id AND c.stay_id=s.id
               AND c.happened_at>=CURRENT_DATE) AS today_count,s.moved_out_on,
            IF(#{desk},p.document_no,NULL) AS document_no,IF(#{desk},s.contact_name,NULL) AS contact_name,
            IF(#{desk},s.contact_phone,NULL) AS contact_phone,
            CASE WHEN NOT #{desk} OR s.discharged_at IS NOT NULL THEN NULL
                 WHEN e.id IS NULL THEN 'NONE'
                 WHEN NOT e.active THEN 'DISABLED'
                 WHEN e.reset_pending THEN 'RESET'
                 WHEN e.activated THEN 'ACTIVE'
                 WHEN i.account_id IS NULL THEN 'UNISSUED'
                 WHEN i.expires_at > NOW() THEN 'PENDING'
                 ELSE 'EXPIRED' END AS elder_account_status
        FROM stay s JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
        JOIN bed b ON b.site_id=s.site_id AND b.id=s.bed_id
        JOIN room r ON r.site_id=b.site_id AND r.id=b.room_id
        JOIN account n ON n.site_id=s.site_id AND n.id=s.nurse_id
        JOIN account a ON a.site_id=s.site_id AND a.id=s.admitted_by
        LEFT JOIN account d ON d.site_id=s.site_id AND d.id=s.discharged_by
        LEFT JOIN account e ON #{desk} AND e.site_id=s.site_id AND e.person_id=s.active_person AND e.role='elder'
        LEFT JOIN account_invitation i ON i.site_id=e.site_id AND i.account_id=e.id
        WHERE s.site_id=#{site}
        """;

    @Select(DETAILS + """
        AND (#{nurse} IS NULL OR (s.nurse_id=#{nurse} AND s.discharged_at IS NULL))
        ORDER BY (s.discharged_at IS NULL) DESC,s.id DESC
        """)
    List<Stay> list(long site, Long nurse, boolean desk);

    @Select(DETAILS + " AND s.active_person=#{person}")
    Stay active(long site, long person, boolean desk);

    @Select("""
        SELECT s.id,s.person_id,s.nurse_id,s.admitted_at,s.discharged_at,EXISTS(SELECT 1 FROM stay_authorization g WHERE g.site_id=s.site_id AND g.stay_id=s.id AND g.revoked_at IS NULL) AS shared,p.name,
               CONCAT(r.room_no,'-',b.position_no) AS bed,s.moved_out_on,p.document_no,s.contact_name,s.contact_phone
        FROM stay s JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
        JOIN bed b ON b.site_id=s.site_id AND b.id=s.bed_id
        JOIN room r ON r.site_id=b.site_id AND r.id=b.room_id
        WHERE s.site_id=#{site} AND s.id=#{id} FOR UPDATE OF s
        """)
    Link lock(long site, long id);

    @Select("SELECT id,name,gender FROM person WHERE site_id=#{site} AND document_no=#{document} FOR UPDATE")
    Identity identity(long site, String document);

    @Select("SELECT MAX(discharged_at) FROM stay WHERE site_id=#{site} AND person_id=#{id}")
    LocalDateTime lastExit(long site, long id);

    @Select("SELECT MAX(discharged_at) FROM stay WHERE site_id=#{site} AND bed_id=#{bed}")
    LocalDateTime lastBedExit(long site, long bed);

    @Select("SELECT NOW()")
    LocalDateTime now();

    @Select("SELECT COUNT(*) FROM stay WHERE site_id=#{site} AND active_person=#{id}")
    int activeCount(long site, long id);

    @Select("SELECT COUNT(*) FROM stay WHERE site_id=#{site} AND nurse_id=#{id} AND discharged_at IS NULL")
    int assigned(long site, long id);

    @Insert("""
        INSERT INTO person(site_id,name,age,gender,level,document_no)
        VALUES(#{site},#{name},#{input.age},#{input.gender},#{input.level},#{document})
        """)
    void createPerson(long site, String name, String document, StayService.Admission input);

    @Insert("""
        INSERT INTO stay(site_id,bed_id,person_id,nurse_id,admitted_by,admitted_at,
                         contact_name,contact_phone,admission_age,admission_level)
        VALUES(#{site},#{input.bedId},#{person},#{input.nurseId},#{actor},#{time},
               #{contact},#{input.contactPhone},#{input.age},#{input.level})
        """)
    void create(long site, long person, long actor, LocalDateTime time, String contact, StayService.Admission input);

    @Select("""
        SELECT EXISTS(SELECT 1 FROM care_record
            WHERE site_id=#{site} AND stay_id=#{id} AND happened_at >= #{from})
        """)
    boolean hasCareSince(long site, long id, LocalDateTime from);

    @Select("SELECT EXISTS(SELECT 1 FROM outing WHERE site_id=#{site} AND open_stay=#{id} AND state='AWAY')")
    boolean isAway(long site, long id);

    @Update("""
        UPDATE stay SET discharged_at=NOW(),settled_at=NOW(),discharged_by=#{actor},moved_out_on=#{day},shared=FALSE
        WHERE site_id=#{site} AND id=#{id} AND discharged_at IS NULL
        """)
    int discharge(long site, long id, long actor, LocalDate day);

    @Insert("""
        INSERT INTO stay_difference(site_id,stay_id,item,amount,transferred)
        VALUES(#{site},#{id},TRIM(#{row.item}),#{row.amount},#{row.transferred})
        """)
    void difference(long site,long id,Checkout.Difference row);

    @Select("SELECT item,amount,transferred FROM stay_difference WHERE site_id=#{site} AND stay_id=#{id} ORDER BY id")
    List<Checkout.Difference> differences(long site, long id);

    @Update("UPDATE stay SET contact_phone=#{phone} WHERE site_id=#{site} AND id=#{id}")
    void phone(long site,long id,String phone);

    @Select("""
        SELECT c.happened_at,c.kind,a.name AS author FROM care_record c
        JOIN account a ON a.site_id=c.site_id AND a.id=c.author_id
        WHERE c.site_id=#{site} AND c.stay_id=#{id}
          AND c.happened_at>=#{day} AND c.happened_at<DATE_ADD(#{day},INTERVAL 1 DAY)
        ORDER BY c.happened_at,c.id
        """)
    List<InquiryService.Answer> answers(long site,long id,LocalDate day);

    @Update("UPDATE stay SET nurse_id=#{nurse} WHERE site_id=#{site} AND id=#{id} AND discharged_at IS NULL")
    void assign(long site, long id, long nurse);
}
