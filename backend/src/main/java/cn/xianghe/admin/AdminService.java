package cn.xianghe.admin;

import cn.xianghe.auth.*;
import cn.xianghe.stay.*;
import cn.xianghe.common.ActivityMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static cn.xianghe.common.BizException.*;

@Service
public class AdminService {
    public record Staff(long id, String name, String role, boolean active, boolean activated) {}
    private final AccountMapper accounts;
    private final AccountService directory;
    private final BedMapper beds;
    private final ActivityMapper log;
    public AdminService(AccountMapper accounts, AccountService directory, BedMapper beds, ActivityMapper log) {
        this.accounts = accounts;
        this.directory = directory;
        this.beds = beds;
        this.log = log;
    }

    public List<Staff> staff(Actor actor) {
        actor.require("admin","desk");
        var query = new QueryWrapper<Account>().select("id","role","name","active","activated")
                .eq("site_id", actor.siteId()).orderByAsc("id");
        if (actor.is("desk")) query.eq("role","care").eq("active", true).eq("activated",true);
        else query.in("role","admin","desk","care");
        return accounts.selectList(query).stream().map(row ->
                new Staff(row.id, row.name, row.role, row.active, row.activated)).toList();
    }

    public void status(Actor actor, long id, boolean active) {
        directory.staffStatus(actor,id,active);
    }

    @Transactional
    public void addRoom(Actor actor, int floor, String room, int count) {
        actor.require("admin");
        if (room.charAt(0)-'0' != floor) throw invalid("房号首位应与楼层一致");
        beds.addRoom(actor.siteId(), floor, room);
        long id = beds.lastId();
        for (int i=1; i<=count; i++) beds.addBed(actor.siteId(), id, i);
        log.log(actor, "新增房间", room + " 室，共 " + count + " 张床");
    }

    public List<ActivityMapper.Activity> recent(Actor actor) {
        actor.require("admin");
        return log.recent(actor.siteId());
    }
}
