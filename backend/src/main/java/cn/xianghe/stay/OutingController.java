package cn.xianghe.stay;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.Api;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/outings")
public class OutingController {
    private final OutingService outings;

    public OutingController(OutingService outings) { this.outings = outings; }

    @GetMapping
    Api<OutingService.Board> board(@RequestAttribute Actor actor) {
        return Api.ok(outings.board(actor));
    }

    @PostMapping
    Api<Void> request(@RequestAttribute Actor actor, @Valid @RequestBody OutingService.Request input) {
        outings.request(actor, input);
        return Api.done();
    }

    @PostMapping("/{id}/action")
    Api<Void> action(@RequestAttribute Actor actor, @PathVariable long id,
                     @Valid @RequestBody OutingService.Action input) {
        outings.action(actor, id, input);
        return Api.done();
    }
}
