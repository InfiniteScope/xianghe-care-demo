package cn.xianghe.stay;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.ActivityMapper;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static cn.xianghe.common.BizException.*;

@Service
public class OutingService {
    public record Board(LocalDateTime now, List<OutingMapper.Resident> residents, List<OutingMapper.View> outings) {}
    public record Request(@Positive long stayId, @NotBlank @Size(max=120) String reason,
                          @NotBlank @Size(max=40) String companion, @NotNull LocalDateTime plannedAt,
                          @NotNull LocalDateTime expectedAt) {}
    public record Action(@NotBlank String action, @Size(max=200) String note) {}

    private enum Operation {
        APPROVE("APPROVED", "批准外出", "PENDING"),
        REJECT("REJECTED", "驳回外出", "PENDING"),
        LEAVE("AWAY", "登记离院", "APPROVED"),
        RETURN("RETURNED", "登记返院", "AWAY"),
        CANCEL("CANCELLED", "取消外出", "PENDING", "APPROVED");

        final String next, label;
        final List<String> allowed;

        Operation(String next, String label, String... allowed) {
            this.next = next;
            this.label = label;
            this.allowed = List.of(allowed);
        }

        void authorize(Actor actor) {
            switch (this) {
                case APPROVE, REJECT -> actor.require("admin");
                case LEAVE, RETURN -> actor.require("desk");
                case CANCEL -> actor.require("elder", "desk", "care");
            }
        }
    }

    private final OutingMapper outings;
    private final StayMapper stays;
    private final ActivityMapper log;

    public OutingService(OutingMapper outings, StayMapper stays, ActivityMapper log) {
        this.outings = outings;
        this.stays = stays;
        this.log = log;
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Board board(Actor actor) {
        actor.require("admin", "desk", "care", "elder");
        return new Board(stays.now(), outings.residents(actor), outings.list(actor));
    }

    private void lockVisibleStay(Actor actor, long stayId) {
        var stay = stays.lock(actor.siteId(), stayId);
        if (stay == null) throw missing();
        if (actor.is("care") && stay.nurseId() != actor.id()) throw denied();
        if (actor.is("elder") && !Objects.equals(stay.personId(), actor.personId())) throw denied();
        if (stay.dischargedAt() != null) throw conflict("本次入住已经结束，请刷新");
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void request(Actor actor, Request input) {
        actor.require("elder", "desk", "care");
        String reason = input.reason().strip(), companion = input.companion().strip();
        if (reason.isEmpty() || companion.isEmpty()) throw invalid("请填写事由和陪同人");
        lockVisibleStay(actor, input.stayId());
        var now = stays.now();
        var planned = input.plannedAt().withNano(0);
        var expected = input.expectedAt().withNano(0);
        if (planned.isBefore(now.withSecond(0).withNano(0)) || planned.getYear() > 9999)
            throw invalid("计划离院时间不能早于当前分钟");
        if (!expected.isAfter(planned) || !expected.isAfter(now) || expected.getYear() > 9999)
            throw invalid("预计返院时间须晚于计划离院时间和当前时间");
        try {
            outings.create(actor, new Request(input.stayId(), reason, companion, planned, expected));
        } catch (DuplicateKeyException duplicate) {
            throw conflict("本次入住已有未结束的外出申请，请刷新查看");
        }
        log.log(actor, "申请外出", "入住 " + input.stayId() + " · 外出单 " + outings.lastId());
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void action(Actor actor, long id, Action input) {
        if (id <= 0) throw invalid("请核对外出单号");
        Operation operation;
        try {
            operation = Operation.valueOf(input.action());
        } catch (IllegalArgumentException invalidAction) {
            throw invalid("请选择有效的外出操作");
        }
        operation.authorize(actor);
        String note = input.note() == null || input.note().isBlank() ? null : input.note().strip();
        if (operation == Operation.REJECT && note == null) throw invalid("请填写驳回原因");

        // 先锁入住单，再读取外出单最新状态，使退住、转派与并发申请采用同一锁顺序。
        Long stayId = outings.stayId(actor.siteId(), id);
        if (stayId == null) throw missing();
        lockVisibleStay(actor, stayId);
        var current = outings.lock(actor.siteId(), id);
        if (current == null) throw missing();
        if (!operation.allowed.contains(current.state())) throw conflict("外出状态已变化，请刷新后核对");
        var now = stays.now();
        if (operation == Operation.APPROVE && now.isAfter(current.expectedAt()))
            throw conflict("已超过预计返院时间，请驳回并重新申请");
        if (operation == Operation.LEAVE && now.isAfter(current.expectedAt()))
            throw conflict("已超过预计返院时间，请取消后重新申请");
        if (outings.transition(actor, id, current.state(), operation.next, now, note) != 1)
            throw conflict("外出状态已变化，请刷新后核对");
        log.log(actor, operation.label, "入住 " + stayId + " · 外出单 " + id);
    }
}
