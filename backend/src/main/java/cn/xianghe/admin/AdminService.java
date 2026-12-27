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
    public record Staff(long id, String name, String role, boolean active) {}
    private final AccountMapper accounts;
    private final StayMapper stays;
    private final BedMapper beds;
    private final ActivityMapper log;
    public AdminService(AccountMapper accounts, StayMapper stays, BedMapper beds, ActivityMapper log) {
        this.accounts = accounts;
        this.stays = stays;
        this.beds = beds;
        this.log = log;
    }

    public List<Staff> staff(Actor actor) {
        actor.require("admin","desk");
        var query = new QueryWrapper<Account>().select("id","role","name","active")
                .eq("site_id", actor.siteId()).orderByAsc("id");
        if (actor.is("desk")) query.eq("role","care").eq("active", true);
        else query.in("role","admin","desk","care");
        return accounts.selectList(query).stream().map(row ->
                new Staff(row.id, row.name, row.role, row.active)).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void status(Actor actor, long id, boolean active) {
        actor.require("admin");
        var account = accounts.lock(actor.siteId(), id);
        if (account == null) throw missing();
        if (!List.of("care","desk").contains(account.role)) throw denied();
        if (account.active == active) return;
        if (!active && stays.assigned(actor.siteId(), id) != 0) throw conflict("请先重新分配该护理员负责的长者");
        accounts.setStatus(actor.siteId(), id, active);
        log.log(actor, active ? "启用员工" : "停用员工", account.name);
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
