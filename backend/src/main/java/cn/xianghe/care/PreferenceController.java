package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.Api;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/preferences/{stayId}")
public class PreferenceController {
    private final PreferenceService preferences;

    public PreferenceController(PreferenceService preferences) {
        this.preferences = preferences;
    }

    @GetMapping
    Api<PreferenceMapper.Preference> get(@RequestAttribute Actor actor, @PathVariable long stayId) {
        return Api.ok(preferences.get(actor, stayId));
    }

    @PostMapping
    Api<PreferenceMapper.Preference> save(@RequestAttribute Actor actor, @PathVariable long stayId,
                                          @Valid @RequestBody PreferenceService.Edit edit) {
        return Api.ok(preferences.save(actor, stayId, edit));
    }
}
