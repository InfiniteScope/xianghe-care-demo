package cn.xianghe.auth;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AccountMapper extends BaseMapper<Account> {
    record Site(String name, String phone) {}
    @Select("SELECT name,phone FROM site WHERE id=#{id}")
    Site site(long id);

    @Select("SELECT * FROM account WHERE site_id=#{site} AND id=#{id} FOR UPDATE")
    Account lock(long site, long id);

    @Update("UPDATE account SET active=#{enabled},session_epoch=session_epoch+1 WHERE site_id=#{site} AND id=#{id}")
    void setStatus(long site, long id, boolean enabled);

    @Update("UPDATE account SET last_login_at=NOW() WHERE id=#{id} AND site_id=#{site}")
    void touch(long site,long id);

    record Link(long accountId,long personId,String name,String bed,String scope) {}

    @Select("""
        SELECT a.id AS account_id,p.id AS person_id,p.name,CONCAT(r.room_no,'-',b.position_no) AS bed,g.scope
        FROM account a LEFT JOIN family_relationship f ON f.site_id=a.site_id AND f.account_id=a.id AND f.active
        JOIN person p ON p.site_id=a.site_id AND p.id=IF(a.role='elder',a.person_id,f.person_id)
        LEFT JOIN stay s ON s.site_id=a.site_id AND s.active_person=p.id
        LEFT JOIN bed b ON b.site_id=a.site_id AND b.id=s.bed_id
        LEFT JOIN room r ON r.site_id=a.site_id AND r.id=b.room_id
        LEFT JOIN stay_authorization g ON g.site_id=a.site_id AND g.stay_id=s.id AND g.recipient=a.id
        WHERE a.site_id=#{site} AND a.active AND a.activated AND a.role IN ('elder','family')
        ORDER BY a.id,p.id
        """)
    java.util.List<Link> links(long site);
}
