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

    @PostMapping("/records")
    Api<Long> add(@RequestAttribute Actor actor, @Valid @RequestBody CareService.Entry input) {
        return Api.ok(service.add(actor, input));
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
    Api<HomeService.Home> home(@RequestAttribute Actor actor) { return Api.ok(home.home(actor)); }

    @PostMapping("/home/revoke")
    Api<Void> revoke(@RequestAttribute Actor actor) {
        home.revoke(actor);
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
