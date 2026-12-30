package cn.xianghe.auth;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface CredentialMapper {
    record Managed(long id,String username,String name,String role,boolean active,boolean activated,
                   boolean supervisor,LocalDateTime lastLoginAt,Long personId,int assigned) {}
    @Select("""
        SELECT a.id,a.username,a.name,a.role,a.active,a.activated,a.supervisor,a.last_login_at,a.person_id,
               (SELECT COUNT(*) FROM stay s WHERE s.site_id=a.site_id AND s.nurse_id=a.id
                 AND s.discharged_at IS NULL) AS assigned
        FROM account a WHERE a.site_id=#{site}
        ORDER BY a.activated,a.active DESC,FIELD(a.role,'admin','desk','care','elder','family'),a.id
        """)
    List<Managed> list(long site);

    @Select("SELECT * FROM account WHERE username=#{username} FOR UPDATE")
    Account lockUsername(String username);

    @Select("SELECT * FROM account WHERE site_id=#{site} AND username=#{username} FOR UPDATE")
    Account atSite(long site,String username);

    @Select("SELECT COUNT(*) FROM account WHERE site_id=#{site} AND person_id=#{person} AND role='elder'")
    int elderExists(long site,long person);

    @Insert("""
        INSERT INTO account(site_id,username,name,role,supervisor,person_id,password_hash,activated)
        VALUES(#{siteId},#{username},#{name},#{role},#{supervisor},#{personId},#{passwordHash},FALSE)
        """)
    @Options(useGeneratedKeys=true,keyProperty="id")
    void create(Account account);

    @Update("UPDATE account SET reset_pending=(activated OR reset_pending),activated=FALSE,session_epoch=session_epoch+1 WHERE site_id=#{site} AND id=#{id}")
    void pending(long site,long id);

    @Delete("DELETE FROM account_invitation WHERE site_id=#{site} AND account_id=#{id}")
    void clear(long site,long id);

    @Insert("""
        INSERT INTO account_invitation(site_id,account_id,digest,issued_by,expires_at)
        VALUES(#{site},#{id},#{digest},#{issuer},#{expires})
        """)
    void issue(long site,long id,String digest,long issuer,LocalDateTime expires);

    @Select("""
        SELECT COUNT(*) FROM account_invitation WHERE site_id=#{site} AND account_id=#{id}
        AND digest=#{digest} AND expires_at > NOW()
        """)
    int valid(long site,long id,String digest);

    @Update("""
        UPDATE account SET password_hash=#{hash},activated=TRUE,reset_pending=FALSE,session_epoch=session_epoch+1
        WHERE site_id=#{site} AND id=#{id}
        """)
    void password(long site,long id,String hash);

    @Update("UPDATE account SET session_epoch=session_epoch+1 WHERE site_id=#{site} AND id=#{id}")
    void revoke(long site,long id);

    @Update("""
        UPDATE account SET role=#{role},supervisor=#{supervisor},session_epoch=session_epoch+1
        WHERE site_id=#{site} AND id=#{id}
        """)
    void position(long site,long id,String role,boolean supervisor);

    @Update("UPDATE staff_assignment SET ended_at=NOW() WHERE site_id=#{site} AND current_staff=#{id}")
    void end(long site,long id);

    @Insert("""
        INSERT INTO staff_assignment(site_id,account_id,role,supervisor,assigned_by)
        VALUES(#{site},#{id},#{role},#{supervisor},#{by})
        """)
    void assign(long site,long id,String role,boolean supervisor,long by);

    @Insert("INSERT INTO audit(site_id,actor_id,action,detail) VALUES(#{site},#{id},'账号激活','已验证一次性激活码并设置密码')")
    void activated(long site,long id);
}
