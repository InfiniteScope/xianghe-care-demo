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
}
