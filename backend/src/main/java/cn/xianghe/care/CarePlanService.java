package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.ActivityMapper;
import cn.xianghe.stay.StayMapper;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static cn.xianghe.common.BizException.*;

@Service
public class CarePlanService {
    public record Plan(String code, String name, String description, List<String> services, int days, int priceFen) {}
    public record Period(long id, String code, String name, LocalDate startOn, LocalDate endOn,
                         Integer priceFen, LocalDateTime createdAt, String action) {}
    public record Resident(long stayId, String name, String bed, List<Period> periods) {}
    public record Board(LocalDate today, List<Plan> plans, List<Resident> residents) {}
    public record Confirmation(@Positive long stayId, @NotBlank @Size(max=24) String code,
                               @NotNull @Pattern(regexp="START|RENEW|SWITCH") String action,
                               @NotNull @PositiveOrZero Long previousId,
                               @NotNull @Pattern(regexp="(?i)[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}") String requestId,
                               LocalDate expectedToday) {}

    // 模拟服务目录。每期按确认时的名称、价款和服务日期独立保存，既往期次不随目录变动。
    private static final List<Plan> PLANS = List.of(
        new Plan("DAILY", "起居关怀", "从早起到入睡，每天有人帮您料理琐事。",
            List.of("晨间洗漱协助", "午后饮水提醒", "睡前物品整理"), 30, 19800),
        new Plan("COMPANY", "陪伴时光", "一起散步、读报，也和家人聊聊天。",
            List.of("每周两次庭院陪伴", "每周一次读报谈心", "每周一次协助视频通话"), 30, 32800),
        new Plan("COMFORT", "安心相伴", "兼顾每日起居和每周陪伴，定期整理衣物。",
            List.of("起居关怀全部服务", "陪伴时光全部服务", "每周一次衣物归整"), 30, 49800)
    );

    private final CarePlanMapper plans;
    private final StayMapper stays;
    private final ActivityMapper log;

    public CarePlanService(CarePlanMapper plans, StayMapper stays, ActivityMapper log) {
        this.plans = plans;
        this.stays = stays;
        this.log = log;
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Board board(Actor actor) {
        actor.require("elder", "care", "admin");
        LocalDate today = stays.now().toLocalDate();
        Map<Long,Resident> residents = new LinkedHashMap<>();
        for (var row : plans.entries(actor)) {
            var resident = residents.computeIfAbsent(row.stayId(),
                id -> new Resident(id, row.name(), row.bed(), new ArrayList<>()));
            if (row.orderId() != null) {
                resident.periods().add(new Period(row.orderId(), row.code(), row.planName(), row.startOn(),
                    row.endOn(), row.priceFen(), row.createdAt(), row.action()));
            }
        }
        return new Board(today, PLANS, List.copyOf(residents.values()));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void confirm(Actor actor, Confirmation input) {
        actor.require("elder");
        long site = actor.siteId(), stayId = input.stayId();
        // 同一次入住的确认、转派、退住共用行锁。退住后不再接受旧页面请求。
        var stay = stays.lock(site, stayId);
        if (stay == null) throw missing();
        if (!Objects.equals(actor.personId(), stay.personId())) throw denied();
        if (stay.dischargedAt() != null) throw conflict("本次入住已经结束，请刷新");

        String request = input.requestId().toLowerCase(Locale.ROOT);
        var receipt = new CarePlanMapper.Receipt(stayId, input.code(), input.action(), input.previousId());
        var accepted = plans.receipt(site, actor.id(), request);
        if (accepted != null) {
            if (!accepted.equals(receipt)) throw conflict("该确认编号已用于其他操作，请刷新后核对");
            return;
        }

        var plan = PLANS.stream().filter(item -> item.code().equals(input.code())).findFirst()
            .orElseThrow(() -> invalid("请选择有效的护理套餐"));
        var latest = plans.latest(site, stayId);
        if (input.previousId() != (latest == null ? 0L : latest.id()))
            throw conflict("套餐记录已变化，请刷新后核对");
        var now = stays.now();
        var today = now.toLocalDate();
        if (input.expectedToday() != null && !input.expectedToday().equals(today))
            throw conflict("日期已变化，请刷新后重新确认服务期");
        if (latest != null && latest.startOn().isAfter(today))
            throw conflict("已有下期待生效套餐，请在下期开始后再办理");

        // 到期日全天有效。续费或换套餐均从下一天接续，不覆盖当前期。
        boolean active = latest != null && !latest.endOn().isBefore(today);
        String action = !active ? "START" : latest.code().equals(plan.code()) ? "RENEW" : "SWITCH";
        if (!action.equals(input.action())) throw conflict("套餐状态已变化，请刷新后重新确认");
        LocalDate start = active ? latest.endOn().plusDays(1) : today;
        LocalDate end = start.plusDays(plan.days() - 1);
        plans.append(actor, receipt, request, plan, start, end, now);
        String label = switch (action) {
            case "RENEW" -> "续费";
            case "SWITCH" -> "换订";
            default -> "开通";
        };
        log.log(actor, label + "护理套餐", "入住单 " + stayId + " · " + plan.name() + " · "
            + start + " 至 " + end + " · 模拟金额 " + BigDecimal.valueOf(plan.priceFen(), 2) + " 元");
    }
}
