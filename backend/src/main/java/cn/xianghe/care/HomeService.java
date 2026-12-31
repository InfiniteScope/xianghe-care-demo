package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.ActivityMapper;
import cn.xianghe.stay.StayMapper;
import cn.xianghe.stay.AccessMapper;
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
    public record Home(Profile stay, List<Summary> records,List<AccessMapper.Resident> residents,
                       List<AccessMapper.Grant> grants,String scope) {}

    private final AccessMapper access;

    private final CareMapper records;
    private final StayMapper stays;
    private final ActivityMapper log;
    public HomeService(CareMapper records, StayMapper stays, ActivityMapper log,AccessMapper access) {
        this.access = access;
        this.records = records;
        this.stays = stays;
        this.log = log;
    }

    @Transactional(readOnly = true)
    public Home home(Actor actor,Long requested) {
        actor.require("elder","family");
        long site=actor.siteId();
        List<AccessMapper.Resident> residents = List.of();
        String scope="CARE";
        Long person=actor.personId();
        if (actor.is("family")) {
            residents=access.residents(site,actor.id());
            Long selectedId=requested;
            var selection=residents.stream().filter(r -> selectedId==null || selectedId==r.stayId()).findFirst();
            if (selection.isEmpty()) return new Home(null,List.of(),residents,List.of(),null);
            person=selection.get().personId();
            scope=selection.get().scope();
            requested=selection.get().stayId();
        }
        if (person==null) throw denied();
        var stay=stays.active(site,person,false);
        if (stay==null || (requested!=null && requested!=stay.id()))
            return new Home(null,List.of(),residents,List.of(),null);
        var profile = new Profile(stay.id(),stay.personId(),stay.name(),stay.age(),stay.gender(),stay.bed(),
                stay.nurse(),stay.admittedAt(),actor.is("family") ? actor.name() : null,stay.shared());
        List<Summary> summaries = List.of();
        if ("CARE".equals(scope)) {
            summaries = records.list(site,null,stay.id(),false).stream()
                    .map(c -> new Summary(c.id(),c.kind(),c.happenedAt(),c.recordedAt(),c.summary(),
                            actor.is("elder") && c.pending())).toList();
        }
        return new Home(profile,summaries,residents,
                actor.is("elder") ? access.grants(site,stay.id()) : List.of(),scope);
    }

    public List<AccessMapper.Resident> permissions(Actor actor) {
        actor.require("family");
        return access.residents(actor.siteId(),actor.id());
    }

    @Transactional
    public void revoke(Actor actor,long stayId,Long account) {
        actor.require("elder");
        if (actor.personId()==null) throw denied();
        var stay=stays.lock(actor.siteId(),stayId);
        if (stay==null || stay.personId()!=actor.personId()) throw missing();
        if (stay.dischargedAt()!=null) throw conflict("本次入住已结束");
        if (access.close(actor.siteId(),stay.id(),account,actor.id(),"本人撤回")==0)
            throw conflict("授权已变更，请刷新");
        access.invalidate(actor.siteId(),stay.personId(),account);
        log.log(actor,"本人撤回共享","入住 "+stay.id()+" · "+(account==null ? "全部家属" : "家属账号 "+account));
    }
}
