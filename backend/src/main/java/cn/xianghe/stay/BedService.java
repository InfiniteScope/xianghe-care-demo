package cn.xianghe.stay;

import cn.xianghe.auth.Actor;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static cn.xianghe.common.BizException.*;

@Service
public class BedService {
    private final BedMapper beds;
    public BedService(BedMapper beds) { this.beds = beds; }

    public List<BedMapper.View> list(Actor actor) {
        actor.require("desk","admin");
        return beds.beds(actor.siteId());
    }

    // 此锁只在提交入住的事务内有效，不跨越用户填单时间。
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockFreeBed(long site, long id) {
        if (beds.lockId(site, id) == null) throw missing();
        if (beds.occupied(site, id) != 0) throw conflict("该床已入住，请另选空床");
    }
}
