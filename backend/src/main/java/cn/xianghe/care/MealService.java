package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.ActivityMapper;
import cn.xianghe.stay.StayMapper;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static cn.xianghe.common.BizException.*;

@Service
public class MealService {
    public record Publication(@NotNull LocalDate date,
                              @NotNull @Pattern(regexp="BREAKFAST|LUNCH|DINNER") String slot,
                              @NotBlank @Size(max=80) String first, @NotBlank @Size(max=80) String second,
                              @Positive Long sampleId) {}
    public record Order(@Positive long stayId, @Positive long menuId,
                        @NotNull @Pattern(regexp="FIRST|SECOND|CANCEL") String choice,
                        @NotNull @Pattern(regexp="FIRST|SECOND|NONE") String previous, @NotNull Boolean sample) {}
    public record Menu(long id, LocalDate date, String slot, String first, String second,
                       boolean closed, boolean sample, Boolean replaceable, Long firstCount, Long secondCount) {}
    public record Week(LocalDate today, LocalDateTime now, List<MealMapper.Resident> residents,
                       List<Menu> menus, List<MealMapper.Selection> orders) {}

    private final MealMapper meals;
    private final StayMapper stays;
    private final ActivityMapper log;

    public MealService(MealMapper meals, StayMapper stays, ActivityMapper log) {
        this.meals = meals;
        this.stays = stays;
        this.log = log;
    }

    // 数据库连接固定为北京时间。发布、点餐、换餐和退餐使用相同的截止时刻。
    private static LocalDateTime deadline(LocalDate date, String slot) {
        int hour = switch (slot) {
            case "BREAKFAST" -> 7;
            case "LUNCH" -> 11;
            case "DINNER" -> 17;
            default -> throw invalid("请选择早餐、午餐或晚餐");
        };
        return date.atTime(hour, 0);
    }

    private static void requireOpen(LocalDate date, String slot, LocalDateTime now) {
        LocalDate start = now.toLocalDate();
        if (date.isBefore(start) || !date.isBefore(start.plusDays(7))) {
            throw invalid("请选择今天起七天内的用餐日期");
        }
        var cutoff = deadline(date, slot);
        if (!now.isBefore(cutoff)) throw invalid("该餐已于 " + cutoff.toLocalTime() + " 截止");
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Week week(Actor actor) {
        actor.require("admin", "desk", "family", "elder", "care");
        long site = actor.siteId();
        var now = stays.now();
        LocalDate today = now.toLocalDate(), end = today.plusDays(7);
        boolean admin = actor.is("admin");
        Map<Long, MealMapper.Portions> totals = new HashMap<>();
        if (admin) {
            for (var counts : meals.counts(site, today, end)) totals.put(counts.menuId(), counts);
        }
        var menus = meals.menus(site, today, end).stream().map(row -> {
            var counts = totals.get(row.id());
            boolean closed = !now.isBefore(deadline(row.date(), row.slot()));
            return new Menu(row.id(), row.date(), row.slot(), row.first(), row.second(), closed, row.sample(),
                    admin ? row.sample() && !closed && counts == null : null,
                    admin ? (counts == null ? 0L : counts.firstCount()) : null,
                    admin ? (counts == null ? 0L : counts.secondCount()) : null);
        }).toList();

        if (!actor.is("elder") && !actor.is("care")) {
            return new Week(today, now, List.of(), menus, List.of());
        }
        Long nurse = actor.is("care") ? actor.id() : null;
        Long person = actor.is("elder") ? actor.personId() : null;
        return new Week(today, now, meals.residents(site, nurse, person), menus,
                meals.orders(site, nurse, person, today, end));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void publish(Actor actor, Publication input) {
        actor.require("admin");
        String first = input.first().strip(), second = input.second().strip();
        if (first.isEmpty() || second.isEmpty()) throw invalid("请填写两套餐食");
        if (first.equalsIgnoreCase(second)) throw invalid("请提供两套不同的餐食");
        if (input.sampleId() != null) {
            // 与选餐时的共享锁互斥。旧页面不能把已经选定的菜品换掉。
            long site = actor.siteId();
            var menu = meals.lockForPublication(site, input.sampleId());
            if (menu == null) throw missing();
            if (!menu.sample() || !menu.date().equals(input.date()) || !menu.slot().equals(input.slot())) {
                throw conflict("菜单已变化，请刷新后核对");
            }
            requireOpen(menu.date(), menu.slot(), stays.now());
            if (meals.hasOrders(site, menu.id())) throw conflict("已有订餐记录，不能替换本餐");
            if (meals.replaceSample(site, menu.id(), first, second, actor.id()) != 1) {
                throw conflict("菜单已变化，请刷新后核对");
            }
            log.log(actor, "发布菜单", menu.date() + " · " + menu.slot() + " · 替换示例 " + menu.id());
            return;
        }
        requireOpen(input.date(), input.slot(), stays.now());
        try {
            meals.publish(actor.siteId(), input.date(), input.slot(), first, second, actor.id());
        } catch (DuplicateKeyException duplicate) {
            throw conflict("该餐已发布，请刷新菜谱");
        }
        log.log(actor, "发布菜单", input.date() + " · " + input.slot());
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void order(Actor actor, Order input) {
        actor.require("elder", "care");
        long site = actor.siteId(), stayId = input.stayId(), menuId = input.menuId();
        // 与转派和退住锁同一张入住单。不同长者可同时读取同一餐的菜单。
        var stay = stays.lock(site, stayId);
        if (stay == null) throw missing();
        if (actor.is("elder") && !Objects.equals(actor.personId(), stay.personId())) throw denied();
        if (actor.is("care") && actor.id() != stay.nurseId()) throw denied();
        if (stay.dischargedAt() != null) throw conflict("该次入住已结束，请刷新");

        var menu = meals.lockMenu(site, menuId);
        if (menu == null) throw missing();
        if (menu.sample() != input.sample()) {
            throw conflict("餐食已更新，请刷新后重新选择");
        }
        String current = meals.lockChoice(site, stayId, menuId);
        requireOpen(menu.date(), menu.slot(), stays.now());
        if (!input.previous().equals(current == null ? "NONE" : current)) {
            throw conflict("选餐已变更，请刷新后核对");
        }
        String choice = input.choice();
        if (choice.equals(current)) throw conflict("已选此套餐，请勿重复提交");
        String action;
        if ("CANCEL".equals(choice)) {
            if (current == null) throw conflict("该餐尚未预订，无法退餐");
            meals.cancel(site, stayId, menuId);
            action = "退餐";
        } else if (current == null) {
            meals.place(site, stayId, menuId, choice, actor.id());
            action = "订餐";
        } else {
            meals.change(site, stayId, menuId, choice, actor.id());
            action = "换餐";
        }
        log.log(actor, action, "入住单 " + stayId + " · 菜单 " + menuId + " · "
                + menu.date() + " " + menu.slot() + " · " + input.previous() + " → " + choice);
    }
}
