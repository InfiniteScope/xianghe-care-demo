package cn.xianghe.stay;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.ActivityMapper;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static cn.xianghe.common.BizException.*;

@Service
public class InquiryService {
    public record Inquiry(@NotBlank @Pattern(regexp=StayService.DOCUMENT) String documentNo,
                          @NotNull LocalDate day, @NotNull Boolean forFamily,
                          @Size(max=40) String contactName, @Size(max=15) String callbackPhone,
                          Boolean callbackConfirmed) {}
    public record Phone(@NotBlank @Pattern(regexp=StayService.PHONE) String phone, @NotNull Boolean identityChecked,
                        @NotNull Boolean residentConfirmed, @NotNull Boolean numberVerified) {}
    // 独立响应模型和 SQL 白名单，防止新增护理字段被带入答复。
    public record Answer(LocalDateTime happenedAt, String kind, String author) {}
    private final StayMapper stays;
    private final ActivityMapper log;

    public InquiryService(StayMapper stays, ActivityMapper log) {
        this.stays = stays;
        this.log = log;
    }

    private StayMapper.Link verifyStay(Actor actor, long id) {
        actor.require("desk");
        var stay = stays.lock(actor.siteId(), id);
        if (stay == null) throw missing();
        return stay;
    }

    @Transactional
    public List<Answer> inquire(Actor actor, long id, Inquiry input) {
        var stay = verifyStay(actor, id);
        if (!stay.documentNo().equalsIgnoreCase(input.documentNo())) throw denied();
        if (input.forFamily() && !(Boolean.TRUE.equals(input.callbackConfirmed())
                && stay.contactName().equals(input.contactName()) && stay.contactPhone().equals(input.callbackPhone()))) {
            throw denied();
        }
        var rows = stays.answers(actor.siteId(),id,input.day());
        log.log(actor, input.forFamily() ? "核验回拨答复" : "前台代查", "入住 " + id + " · " + input.day());
        return rows;
    }

    @Transactional
    public void changePhone(Actor actor, long id, Phone input) {
        var stay = verifyStay(actor, id);
        if (!input.identityChecked() || !input.residentConfirmed() || !input.numberVerified()) {
            throw invalid("须核实到场家属证件、与长者当面确认并拨通新号码");
        }
        if (input.phone().equals(stay.contactPhone())) throw invalid("新号码与留存号码相同");
        stays.phone(actor.siteId(),id,input.phone());
        log.log(actor,"核验换号","入住 " + id + " · 核证、当面确认及新号验证完成");
    }
}
