package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.Api;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/care-plans")
public class CarePlanController {
    private final CarePlanService plans;

    public CarePlanController(CarePlanService plans) { this.plans = plans; }

    @GetMapping
    Api<CarePlanService.Board> board(@RequestAttribute Actor actor) {
        return Api.ok(plans.board(actor));
    }

    @PostMapping
    Api<Void> confirm(@RequestAttribute Actor actor, @Valid @RequestBody CarePlanService.Confirmation input) {
        plans.confirm(actor, input);
        return Api.done();
    }
}
