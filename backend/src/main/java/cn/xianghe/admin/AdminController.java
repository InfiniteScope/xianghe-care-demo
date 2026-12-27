package cn.xianghe.admin;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.*;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AdminController {
    record Status(@NotNull Boolean active) {}
    record Room(@Min(1) @Max(9) int floor, @NotNull @Pattern(regexp="[1-9][0-9]{2}") String room,
                @Min(1) @Max(6) int beds) {}
    private final AdminService service;
    public AdminController(AdminService service) { this.service = service; }

    @GetMapping("/staff")
    Api<List<AdminService.Staff>> staff(@RequestAttribute Actor actor) { return Api.ok(service.staff(actor)); }

    @PostMapping("/staff/{id}/status")
    Api<Void> status(@RequestAttribute Actor actor, @PathVariable long id, @Valid @RequestBody Status input) {
        service.status(actor, id, input.active());
        return Api.done();
    }

    @PostMapping("/rooms")
    Api<Void> room(@RequestAttribute Actor actor, @Valid @RequestBody Room input) {
        service.addRoom(actor, input.floor(), input.room(), input.beds());
        return Api.done();
    }

    @GetMapping("/audit")
    Api<List<ActivityMapper.Activity>> audit(@RequestAttribute Actor actor) { return Api.ok(service.recent(actor)); }
}
