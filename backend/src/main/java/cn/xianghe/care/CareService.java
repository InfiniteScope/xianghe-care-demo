package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.ActivityMapper;
import cn.xianghe.stay.*;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static cn.xianghe.common.BizException.*;

@Service
public class CareService {
    private static final String REQUEST_ID = "(?i)[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}";
    public record Entry(@Positive long stayId, @NotBlank @Size(max=40) String kind, @NotNull LocalDateTime happenedAt,
                        @NotBlank @Size(max=500) String summary, @Size(max=500) String internalNote,
                        @NotNull @Pattern(regexp=REQUEST_ID) String requestId) {}
    public record Correction(@NotBlank @Size(max=40) String kind, @NotNull LocalDateTime happenedAt,
                             @NotBlank @Size(max=500) String summary, @Size(max=500) String internalNote,
                             @NotBlank @Size(max=200) String reason, @NotNull @Min(0) Integer revision,
                             @NotNull Boolean expectedPending) {}
    private final CareMapper records;
    private final StayMapper stays;
    private final ActivityMapper log;

    public CareService(CareMapper records, StayMapper stays, ActivityMapper log) {
        this.records = records;
        this.stays = stays;
        this.log = log;
    }

    public List<CareMapper.Record> list(Actor actor) {
        actor.require("admin","care");
        return records.list(actor.siteId(), actor.is("care") ? actor.id() : null, null, actor.supervisor());
    }

    public record Overview(LocalDate today, List<CareMapper.Day> days, long pending) {}

    @Transactional(readOnly = true)
    public Overview overview(Actor actor) {
        actor.require("admin");
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        var days = records.dailyCounts(actor.siteId(), today.minusDays(6).atStartOfDay(),
                today.plusDays(1).atStartOfDay());
        long pending = actor.supervisor() ? records.pendingReview(actor.siteId()) : 0;
        return new Overview(today, days, pending);
    }

    private CareMapper.Current record(Actor actor, long id) {
        var current = records.lock(actor.siteId(), id);
        if (current == null) throw missing();
        return current;
    }

    private StayMapper.Link assigned(Actor actor, long stayId) {
        var stay = stays.lock(actor.siteId(), stayId);
        if (stay == null) throw missing();
        if (actor.is("care") && (stay.nurseId() != actor.id() || stay.dischargedAt() != null)) throw denied();
        return stay;
    }

    private void validateTime(StayMapper.Link stay, LocalDateTime time) {
        // 入住当分钟的表单会保留原始秒数。
        if (time.isBefore(stay.admittedAt())
                || time.isAfter(LocalDateTime.now(ZoneId.of("Asia/Shanghai")))
                || (stay.dischargedAt()!=null && time.isAfter(stay.dischargedAt()))
                || (stay.movedOutOn()!=null && time.toLocalDate().isAfter(stay.movedOutOn()))) {
            throw invalid("实际护理时间不能在未来或超出本次入住期间");
        }
    }

    private String note(String input) { return input == null ? "" : input.strip(); }

    // 只保存初次提交的指纹。更正后也能识别原请求，无需复制一份含内部备注的原文。
    private String fingerprint(Entry input) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String part : List.of(Long.toString(input.stayId()), input.happenedAt().toString(),
                    input.kind().strip(), input.summary().strip(), note(input.internalNote()))) {
                // 用长度区分包含分隔符、换行等字符的相邻字段。
                digest.update((part.length() + ":").getBytes(StandardCharsets.UTF_8));
                digest.update(part.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record Registration(boolean saved, Long recordId) {}

    // 只核对本人本次登记。与写入、转派、退住共用入住行锁，等待正在提交的登记完成。
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Registration receipt(Actor actor, Long stayId, String requestId) {
        actor.require("care");
        if (stayId == null || stayId <= 0 || requestId == null || !requestId.matches(REQUEST_ID))
            throw invalid("请核对入住单和登记编号");
        var stay = assigned(actor, stayId);
        var original = records.receipt(actor.siteId(), actor.id(), requestId.toLowerCase(Locale.ROOT));
        return original != null && original.stayId() == stay.id()
            ? new Registration(true, original.id()) : new Registration(false, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long add(Actor actor, Entry input) {
        actor.require("care");
        // 和分工、退住共用入住行锁，重投也须重新核实当次分工。跨入住抢号由唯一索引兜底。
        var stay = assigned(actor, input.stayId());
        String requestId = input.requestId().toLowerCase(Locale.ROOT);
        String fingerprint = fingerprint(input);
        var accepted = records.receipt(actor.siteId(), actor.id(), requestId);
        if (accepted != null) {
            if (!fingerprint.equals(accepted.fingerprint())) throw conflict("本次登记已保存过其他内容，请先核对护理记录");
            return accepted.id();
        }
        validateTime(stay, input.happenedAt());
        records.add(actor.siteId(), stay.id(), actor.id(), input.kind().strip(),
                input.happenedAt(), input.summary().strip(), note(input.internalNote()), requestId, fingerprint);
        long id = records.lastId();
        log.log(actor, "登记护理", stay.name() + " · " + input.kind() + " · 记录 " + id);
        return id;
    }

    @Transactional
    public List<CareMapper.Change> history(Actor actor, long id) {
        actor.require("care","admin");
        assigned(actor, record(actor, id).stayId());
        return records.history(actor.siteId(), id);
    }

    @Transactional
    public void correct(Actor actor, long id, Correction change) {
        actor.require("care", "admin");
        var current = record(actor, id);
        var stay = assigned(actor, current.stayId());
        if (actor.is("admin")) {
            if (!current.pending() || !mayInvestigate(actor, stay, current)) throw denied();
        } else if (current.authorId() != actor.id() || !current.authorAvailable()) {
            throw denied();
        }
        if (current.revision() != change.revision()) throw conflict("记录已更新，请刷新后重新核对");
        // 申请核对不更改内容版本。旧表单不能顺带办结打开后才收到的申请。
        if (current.pending() != change.expectedPending()) throw conflict("核对状态已变化，请刷新后查看最新申请再处理");
        if (!current.happenedAt().equals(change.happenedAt())) validateTime(stay, change.happenedAt());
        records.snapshot(actor.siteId(), id, actor.id(), change.reason().strip());
        records.correct(actor.siteId(), id, change.kind().strip(), change.happenedAt(),
                change.summary().strip(), note(change.internalNote()));
        log.log(actor, actor.is("admin") ? "交接复核" : "更正护理", stay.name() + " · 记录 " + id);
    }

    private boolean mayInvestigate(Actor actor, StayMapper.Link stay, CareMapper.Current current) {
        return actor.is("admin") && actor.supervisor()
                && (stay.dischargedAt()!=null || stay.nurseId()!=current.authorId() || !current.authorAvailable());
    }

    @Transactional
    public void report(Actor actor, long id, String reason) {
        actor.require("admin");
        var current = record(actor, id);
        var stay = assigned(actor, current.stayId());
        if (!mayInvestigate(actor, stay, current)) throw denied();
        if (current.pending()) throw conflict("本条护理已有待核实的异议");
        records.request(actor.siteId(), id, reason.strip());
        log.log(actor, "登记异议", "入住 " + stay.id() + " · 记录 " + id);
    }

    @Transactional
    public void request(Actor actor, long id) {
        actor.require("elder");
        var current = record(actor, id);
        var stay = assigned(actor, current.stayId());
        if (actor.personId() == null || stay.personId() != actor.personId() || stay.dischargedAt() != null) throw denied();
        if (!current.pending()) {
            records.request(actor.siteId(), id, "长者本人申请核对");
            log.log(actor, "申请核对", stay.name() + " · 记录 " + id);
        }
    }
}
