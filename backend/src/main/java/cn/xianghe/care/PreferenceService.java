package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.ActivityMapper;
import jakarta.validation.constraints.*;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static cn.xianghe.common.BizException.*;

@Service
public class PreferenceService {
    public record Edit(@NotNull @Size(max=160) String favorites,
                       @NotNull @Size(max=160) String avoidances,
                       @NotNull @Size(max=160) String interests,
                       @NotNull @Size(max=160) String habits,
                       @NotNull @PositiveOrZero Integer revision) {}

    private final PreferenceMapper preferences;
    private final ActivityMapper log;

    public PreferenceService(PreferenceMapper preferences, ActivityMapper log) {
        this.preferences = preferences;
        this.log = log;
    }

    private void checkAssignment(Actor actor, long stayId, boolean lock) {
        if (stayId <= 0) throw invalid("请核对入住单号");
        var stay = lock ? preferences.lockAssignment(actor.siteId(), stayId)
                        : preferences.assignment(actor.siteId(), stayId);
        if (stay == null) throw missing();
        if (actor.is("elder") && !Objects.equals(actor.personId(), stay.personId())) throw denied();
        if (actor.is("care") && actor.id() != stay.nurseId()) throw denied();
        if (stay.dischargedAt() != null) throw conflict("本次入住已结束，请刷新");
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public PreferenceMapper.Preference get(Actor actor, long stayId) {
        actor.require("elder", "care");
        checkAssignment(actor, stayId, false);
        var preference = preferences.find(actor.siteId(), stayId);
        return preference == null ? new PreferenceMapper.Preference(stayId, "", "", "", "", 0, null) : preference;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public PreferenceMapper.Preference save(Actor actor, long stayId, Edit input) {
        actor.require("elder");
        // 首次填写与退住也锁同一张入住单。清空时保留空内容和递增版本，防止旧页面重新写回。
        checkAssignment(actor, stayId, true);
        long site = actor.siteId();
        Edit edit = new Edit(input.favorites().strip(), input.avoidances().strip(),
                input.interests().strip(), input.habits().strip(), input.revision());
        if (edit.revision() == 0 && preferences.find(site, stayId) == null) {
            preferences.create(site, stayId, edit);
        } else if (preferences.update(site, stayId, edit) != 1) {
            throw conflict("喜好已在其他页面修改，请重新核对");
        }
        log.log(actor, "更新个人喜好", "入住单 " + stayId + " · 版本 " + (edit.revision() + 1));
        return preferences.find(site, stayId);
    }
}
