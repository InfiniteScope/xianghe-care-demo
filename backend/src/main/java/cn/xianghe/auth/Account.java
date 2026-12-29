package cn.xianghe.auth;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("account")
public class Account {
    @TableId public Long id;
    public long siteId;
    public String username;
    public String passwordHash;
    public String role;
    public String name;
    public boolean active;
    public boolean activated = true;
    public boolean resetPending;
    public boolean supervisor;
    public Long personId;
    public int sessionEpoch;
}
