package cn.xianghe.stay;

import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AccessMapper {
    record Linked(long id,String username,String name,boolean active,boolean activated,boolean resetPending,
                  String kinship,String scope,Long accessVersion,Boolean firstInviteIssued,Boolean firstInviteExpired) {}
    record Grant(long accountId,String name,String kinship,String scope) {}
    record Resident(long stayId,long personId,String name,String kinship,String scope) {}

    // Use the same database clock as the activation check. Resets belong to the administrator.
    String FIRST_INVITE = """
        CASE WHEN a.active AND NOT a.activated AND NOT a.reset_pending
             THEN (i.account_id IS NOT NULL) END AS first_invite_issued,
        CASE WHEN a.active AND NOT a.activated AND NOT a.reset_pending AND i.account_id IS NOT NULL
             THEN (i.expires_at <= NOW()) END AS first_invite_expired
        """;
    @Select("""
        SELECT a.id,a.username,a.name,a.active,a.activated,a.reset_pending,NULL AS kinship,NULL AS scope,NULL AS access_version,
        """ + FIRST_INVITE + """
        FROM account a
        LEFT JOIN account_invitation i ON i.site_id=a.site_id AND i.account_id=a.id
        WHERE a.site_id=#{site} AND a.person_id=#{person} AND a.role='elder'
        """)
    Linked elder(long site,long person);

    @Select("""
        SELECT a.id,a.username,a.name,a.active,a.activated,a.reset_pending,r.kinship,g.scope,r.access_version,
        """ + FIRST_INVITE + """
        FROM family_relationship r JOIN account a ON a.site_id=r.site_id AND a.id=r.account_id AND a.role='family'
        LEFT JOIN account_invitation i ON i.site_id=a.site_id AND i.account_id=a.id
        LEFT JOIN stay_authorization g ON g.site_id=r.site_id AND g.stay_id=#{stay} AND g.recipient=a.id
        WHERE r.site_id=#{site} AND r.person_id=#{person} AND r.active ORDER BY a.id
        """)
    List<Linked> families(long site,long person,long stay);

    String EFFECTIVE = """
        FROM stay_authorization g JOIN stay s ON s.site_id=g.site_id AND s.id=g.stay_id
        JOIN person p ON p.site_id=s.site_id AND p.id=s.person_id
        JOIN family_relationship r ON r.site_id=s.site_id AND r.person_id=p.id AND r.account_id=g.account_id
        JOIN account a ON a.site_id=r.site_id AND a.id=r.account_id
        WHERE s.site_id=#{site} AND s.discharged_at IS NULL AND g.revoked_at IS NULL AND r.active
          AND a.role='family' AND a.active AND a.activated
        """;

    @Select("SELECT s.id AS stay_id,p.id AS person_id,p.name,r.kinship,g.scope "+EFFECTIVE+
            " AND g.account_id=#{account} ORDER BY s.id")
    List<Resident> residents(long site,long account);

    @Select("SELECT a.id AS account_id,a.name,r.kinship,g.scope "+EFFECTIVE+
            " AND g.stay_id=#{stay} ORDER BY a.id")
    List<Grant> grants(long site,long stay);

    @Select("""
        SELECT COUNT(*) FROM family_relationship
        WHERE site_id=#{site} AND person_id=#{person} AND account_id=#{account} AND active
        """)
    int related(long site,long person,long account);

    @Insert("""
        INSERT INTO family_relationship(site_id,person_id,account_id,kinship,verified_by)
        VALUES(#{site},#{person},#{account},#{kinship},#{actor})
        ON DUPLICATE KEY UPDATE kinship=#{kinship},verified_by=#{actor},verified_at=NOW(),active=TRUE,access_version=access_version+1
        """)
    void link(long site,long person,long account,String kinship,long actor);

    // 与当次入住锁配合，避免旧的前台界面覆盖长者后来的决定。
    @Update("""
        UPDATE family_relationship SET access_version=access_version+1
        WHERE site_id=#{site} AND person_id=#{person} AND account_id=#{account}
          AND active AND access_version=#{version}
        """)
    int claim(long site,long person,long account,long version);

    @Update("""
        UPDATE family_relationship SET access_version=access_version+1
        WHERE site_id=#{site} AND active
          AND (#{person} IS NULL OR person_id=#{person})
          AND (#{account} IS NULL OR account_id=#{account})
          AND (#{person} IS NOT NULL OR #{account} IS NOT NULL)
        """)
    void invalidate(long site,Long person,Long account);

    @Update("""
        UPDATE family_relationship SET active=FALSE
        WHERE site_id=#{site} AND person_id=#{person} AND account_id=#{account}
        """)
    void unlink(long site,long person,long account);

    @Insert("""
        INSERT INTO stay_authorization(site_id,stay_id,account_id,scope,basis,granted_by)
        VALUES(#{site},#{stay},#{account},#{scope},'当面核验本人意愿与接收人',#{actor})
        """)
    void grant(long site,long stay,long account,String scope,long actor);

    @Update("""
        UPDATE stay_authorization SET revoked_at=NOW(),revoked_by=#{actor},end_reason=#{reason}
        WHERE site_id=#{site} AND stay_id=#{stay} AND revoked_at IS NULL
          AND (#{account} IS NULL OR account_id=#{account})
        """)
    int close(long site,long stay,Long account,long actor,String reason);

    @Update("""
        UPDATE stay_authorization SET revoked_at=NOW(),revoked_by=#{actor},end_reason=#{reason}
        WHERE site_id=#{site} AND account_id=#{account} AND revoked_at IS NULL
        """)
    void revokeAccount(long site,long account,long actor,String reason);

    default void closeAccount(long site,long account,long actor,String reason) {
        revokeAccount(site,account,actor,reason);
        invalidate(site,null,account);
    }
}
