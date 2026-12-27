package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.ActivityMapper;
import cn.xianghe.stay.StayMapper;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static cn.xianghe.common.BizException.*;

@Service
public class HomeService {
    // 客户端只拿到专用投影，新增院内字段时不会自动出现在客户端。
    public record Profile(long id, long personId, String name, int age, String gender, String bed,
                          String nurse, LocalDateTime admittedAt, String familyName, boolean shared) {}
    public record Summary(long id, String kind, LocalDateTime happenedAt, LocalDateTime recordedAt,
                          String summary, boolean pending) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Home(Profile stay, List<Summary> records) {}

    private final CareMapper records;
    private final StayMapper stays;
    private final ActivityMapper log;
    public HomeService(CareMapper records, StayMapper stays, ActivityMapper log) {
        this.records = records;
        this.stays = stays;
        this.log = log;
    }

    @Transactional(readOnly = true)
    public Home home(Actor actor) {
        actor.require("elder","family");
        if (actor.personId() == null) throw denied();
        var s = stays.active(actor.siteId(), actor.personId(), false);
        if (s == null || (actor.is("family") && !s.shared())) return new Home(null, List.of());
        var profile = new Profile(s.id(), s.personId(), s.name(), s.age(), s.gender(), s.bed(),
                s.nurse(), s.admittedAt(), s.familyName(), s.shared());
        var summaries = records.list(actor.siteId(), null, s.id(), false).stream()
                .map(c -> new Summary(c.id(), c.kind(), c.happenedAt(), c.recordedAt(), c.summary(),
                        actor.is("elder") && c.pending())).toList();
        return new Home(profile, summaries);
    }

    @Transactional
    public void revoke(Actor actor) {
        actor.require("elder");
        if (actor.personId() == null) throw denied();
        var active = stays.active(actor.siteId(), actor.personId(), false);
        if (active == null) throw missing();
        var stay = stays.lock(actor.siteId(), active.id());
        if (stay == null || stay.dischargedAt() != null) throw conflict("本次入住已结束");
        stays.share(actor.siteId(), stay.id(), false);
        log.log(actor, "本人撤回共享", "入住 " + stay.id());
    }
}
