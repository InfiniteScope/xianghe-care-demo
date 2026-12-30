package cn.xianghe.care;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.Api;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/meals")
public class MealController {
    private final MealService meals;

    public MealController(MealService meals) { this.meals = meals; }

    @GetMapping
    Api<MealService.Week> week(@RequestAttribute Actor actor) {
        return Api.ok(meals.week(actor));
    }

    @PostMapping("/menu")
    Api<Void> publish(@RequestAttribute Actor actor, @Valid @RequestBody MealService.Publication input) {
        meals.publish(actor, input);
        return Api.done();
    }

    @PostMapping("/order")
    Api<Void> order(@RequestAttribute Actor actor, @Valid @RequestBody MealService.Order input) {
        meals.order(actor, input);
        return Api.done();
    }
}
