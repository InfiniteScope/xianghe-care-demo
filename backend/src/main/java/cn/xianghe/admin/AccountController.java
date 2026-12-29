package cn.xianghe.admin;

import cn.xianghe.auth.*;
import cn.xianghe.common.Api;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {
    record Create(@NotBlank @Pattern(regexp=CredentialService.USERNAME) String username,
                  @NotBlank @Size(max=40) String name,@NotBlank String role,@NotNull Boolean supervisor) {}
    record Status(@NotNull Boolean active) {}
    record Position(@NotBlank String role,@NotNull Boolean supervisor) {}

    private final AccountService service;
    public AccountController(AccountService service) { this.service=service; }

    @GetMapping
    Api<List<CredentialMapper.Managed>> list(@RequestAttribute Actor actor) { return Api.ok(service.list(actor)); }

    @PostMapping("/staff")
    Api<CredentialService.Invite> create(@RequestAttribute Actor actor,@Valid @RequestBody Create input) {
        return Api.ok(service.create(actor,input.name(),input.username(),input.role(),input.supervisor()));
    }

    @PostMapping("/{id}/invite")
    Api<CredentialService.Invite> invite(@RequestAttribute Actor actor,@PathVariable long id) {
        return Api.ok(service.invite(actor,id));
    }

    @PostMapping("/{id}/status")
    Api<Void> status(@RequestAttribute Actor actor,@PathVariable long id,@Valid @RequestBody Status input) {
        service.status(actor,id,input.active());
        return Api.done();
    }

    @PostMapping("/{id}/position")
    Api<Void> position(@RequestAttribute Actor actor,@PathVariable long id,@Valid @RequestBody Position input) {
        service.position(actor,id,input.role(),input.supervisor());
        return Api.done();
    }

    @PostMapping("/{id}/sessions/revoke")
    Api<Void> revoke(@RequestAttribute Actor actor,@PathVariable long id) {
        service.revoke(actor,id);
        return Api.done();
    }
}
