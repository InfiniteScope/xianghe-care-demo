package cn.xianghe.stay;

import cn.xianghe.auth.*;
import cn.xianghe.common.ActivityMapper;
import java.util.*;
import java.time.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import jakarta.validation.constraints.*;
import static cn.xianghe.common.BizException.*;

@Service
public class StayService {
    static final String DOCUMENT = "(?i)SIM-[A-Z0-9-]{1,24}";
    static final String PHONE = "[0-9]{6,15}";
    public record Admission(@Positive long bedId, @Positive long nurseId, @Positive Long personId,
                            @NotBlank @Size(max=40) String name, @NotNull @Min(1) @Max(120) Integer age,
                            @NotBlank @Pattern(regexp="男|女") String gender,
                            @NotBlank @Pattern(regexp="自理|半自理|失能") String level,
                            @NotBlank @Pattern(regexp=DOCUMENT) String documentNo,
                            @NotBlank @Size(max=40) String contactName,
                            @NotBlank @Pattern(regexp=PHONE) String contactPhone, @NotNull LocalDate admittedOn) {}
    private final StayMapper stays;
    private final AccessMapper access;
    private final BedService beds;
    private final BedMapper ids;
    private final AccountMapper accounts;
    private final CredentialService credentials;
    private final ActivityMapper log;

    public StayService(StayMapper stays, BedService beds, BedMapper ids, AccountMapper accounts,
                       ActivityMapper log, AccessMapper access, CredentialService credentials) {
        this.credentials = credentials;
        this.access = access;
        this.stays = stays;
        this.beds = beds;
        this.ids = ids;
        this.accounts = accounts;
        this.log = log;
    }

    public List<Stay> list(Actor actor) {
        actor.require("admin","desk","care");
        return stays.list(actor.siteId(), actor.is("care") ? actor.id() : null, actor.is("desk"));
    }

    private void requireNurse(long site, long nurse) {
        var target = accounts.lock(site, nurse);
        if (target == null || !target.role.equals("care") || !target.active || !target.activated) throw invalid("请选择本院在岗护理员");
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long admit(Actor actor, Admission input) {
        actor.require("desk");
        long site = actor.siteId();
        beds.lockFreeBed(site, input.bedId());
        requireNurse(site, input.nurseId());
        String document = input.documentNo().toUpperCase(Locale.ROOT);
        var identity = stays.identity(site, document);
        if (input.personId()!=null && (identity==null || identity.id()!=input.personId())) throw missing();
        long person;
        if (identity == null) {
            try {
                stays.createPerson(site, input.name().strip(), document, input);
            } catch (DuplicateKeyException race) {
                throw conflict("该模拟证件已登记，请核对在住状态");
            }
            person = ids.lastId();
        } else {
            person = identity.id();
            if (stays.activeCount(site, person)>0) throw conflict("这位长者已在住，请核对原档案");
            if (!identity.name().equals(input.name().strip()) || !identity.gender().equals(input.gender())) {
                throw invalid("模拟证件与原档案不符，请核对姓名和性别");
            }
        }
        // 以办结时刻为界。同日复床或换床再住时，取人、床两者较晚的办结时刻。
        if (input.admittedOn().getYear()<1000) throw invalid("请核对入住日");
        var now = stays.now();
        var start = input.admittedOn().equals(now.toLocalDate()) ? now : input.admittedOn().atStartOfDay();
        if (start.isAfter(now)) throw invalid("入住日不能晚于今天");
        var last = stays.lastExit(site,person);
        var bedExit = stays.lastBedExit(site,input.bedId());
        if (bedExit != null && (last == null || bedExit.isAfter(last))) last = bedExit;
        if (last != null && start.isBefore(last)) {
            if (input.admittedOn().isBefore(last.toLocalDate()))
                throw invalid("请核对床位和长者的退住记录，入住日不能早于 " + last.toLocalDate());
            start=last;
        }
        stays.create(site, person, actor.id(), start, input.contactName().strip(), input);
        long id = ids.lastId();
        var link = stays.lock(site, id);
        credentials.prepareElder(actor,person,link.name());
        log.log(actor, "办理入住", link.name() + " 入住 " + link.bed() + " 床，档案 " + person);
        return id;
    }

    public StayMapper.Link lockActive(long site, long id) {
        var stay = stays.lock(site, id);
        if (stay == null) throw missing();
        if (stay.dischargedAt() != null) throw conflict("本次入住已经结束，请刷新");
        return stay;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void discharge(Actor actor, long id, Checkout input) {
        actor.require("desk");
        long site = actor.siteId();
        var stay = lockActive(site, id);
        input.verify(stay.admittedAt().toLocalDate(), stays.now().toLocalDate());
        // 外出和护理也先锁同一入住单。拿到锁后读取最新状态，按实际护理时刻核对搬离日。
        if (stays.isAway(site,id))
            throw conflict("外出单尚未登记返院。已返院请按实登记，仍未归请先处理未归情况");
        if (stays.hasCareSince(site,id,input.movedOutOn().plusDays(1).atStartOfDay()))
            throw conflict("搬离日之后仍有护理记录，请核对实际搬离日期和护理发生时间");
        for (var row : input.differences()) stays.difference(site,id,row);
        if (stays.discharge(site,id,actor.id(),input.movedOutOn()) != 1) throw conflict("请重新核对入住状态");
        access.close(site,id,null,actor.id(),"退住");
        log.log(actor, "办理退住", "入住 " + id + " · " + input.movedOutOn() + " 搬离，已交接、对账，移交 "
                + input.differences().size() + " 笔差异，腾出 " + stay.bed() + " 床并结束共享");
    }

    @Transactional
    public List<Checkout.Difference> differences(Actor actor, long id) {
        actor.require("desk");
        var stay = stays.lock(actor.siteId(),id);
        if (stay == null) throw missing();
        if (stay.dischargedAt() == null) throw conflict("本次入住尚未办结");
        return stays.differences(actor.siteId(),id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void assign(Actor actor, long id, long nurse) {
        actor.require("admin");
        requireNurse(actor.siteId(), nurse);
        var stay = lockActive(actor.siteId(), id);
        stays.assign(actor.siteId(), id, nurse);
        log.log(actor, "调整分工", stay.name() + " 的护理员 " + stay.nurseId() + " → " + nurse);
    }
}
