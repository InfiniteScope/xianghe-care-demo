package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.Api;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class CareController {
    private final CareService service;
    private final HomeService home;

    public CareController(CareService service, HomeService home) { this.service = service; this.home = home; }

    @GetMapping("/records")
    Api<List<CareMapper.Record>> list(@RequestAttribute Actor actor) { return Api.ok(service.list(actor)); }

    @GetMapping("/records/overview")
    Api<CareService.Overview> overview(@RequestAttribute Actor actor) { return Api.ok(service.overview(actor)); }

    @PostMapping("/records")
    Api<Long> add(@RequestAttribute Actor actor, @Valid @RequestBody CareService.Entry input) {
        return Api.ok(service.add(actor, input));
    }

    @GetMapping("/records/receipt")
    Api<CareService.Registration> receipt(@RequestAttribute Actor actor,
            @RequestParam(required=false) Long stayId, @RequestParam(required=false) String requestId) {
        return Api.ok(service.receipt(actor, stayId, requestId));
    }

    @PostMapping("/records/{id}/correct")
    Api<Void> correct(@RequestAttribute Actor actor, @PathVariable long id,
                      @Valid @RequestBody CareService.Correction change) {
        service.correct(actor, id, change);
        return Api.done();
    }

    @GetMapping("/records/{id}/history")
    Api<List<CareMapper.Change>> history(@RequestAttribute Actor actor, @PathVariable long id) {
        return Api.ok(service.history(actor, id));
    }

    @GetMapping("/home")
    Api<HomeService.Home> home(@RequestAttribute Actor actor,@RequestParam(required=false) Long stayId) {
        return Api.ok(home.home(actor,stayId));
    }

    @GetMapping("/home/permissions")
    Api<List<cn.xianghe.stay.AccessMapper.Resident>> permissions(@RequestAttribute Actor actor) {
        return Api.ok(home.permissions(actor));
    }

    record Revoke(@Positive long stayId,@Positive Long accountId) {}

    @PostMapping("/home/revoke")
    Api<Void> revoke(@RequestAttribute Actor actor,@Valid @RequestBody Revoke input) {
        home.revoke(actor,input.stayId(),input.accountId());
        return Api.done();
    }

    record Report(@NotBlank @Size(max=200) String reason) {}

    @PostMapping("/records/{id}/report")
    Api<Void> report(@RequestAttribute Actor actor, @PathVariable long id, @Valid @RequestBody Report input) {
        service.report(actor,id,input.reason());
        return Api.done();
    }

    @PostMapping("/records/{id}/request")
    Api<Void> request(@RequestAttribute Actor actor, @PathVariable long id) {
        service.request(actor, id);
        return Api.done();
    }
}
