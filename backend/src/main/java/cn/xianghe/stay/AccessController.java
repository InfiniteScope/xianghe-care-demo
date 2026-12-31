package cn.xianghe.stay;

import cn.xianghe.auth.*;
import cn.xianghe.common.Api;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/stays/{id}")
public class AccessController {
    record Elder(@NotBlank @Pattern(regexp=CredentialService.USERNAME) String username,@NotNull @AssertTrue Boolean verified) {}
    record Checked(@NotNull @AssertTrue Boolean verified) {}
    record Unlink(@NotNull @PositiveOrZero Long accessVersion,@NotNull @AssertTrue Boolean verified) {}
    record Scope(@NotNull @PositiveOrZero Long accessVersion,@NotBlank @Pattern(regexp="PROFILE|CARE|NONE") String scope,@NotNull @AssertTrue Boolean verified) {}
    private final AccessService service;
    public AccessController(AccessService service) { this.service=service; }

    @GetMapping("/access")
    Api<AccessService.Access> access(@RequestAttribute Actor actor,@PathVariable long id) {
        return Api.ok(service.summary(actor,id));
    }

    @PostMapping("/elder")
    Api<CredentialService.Invite> elder(@RequestAttribute Actor actor,@PathVariable long id,@Valid @RequestBody Elder data) {
        return Api.ok(service.elder(actor,id,data.username()));
    }

    @PostMapping("/families")
    Api<CredentialService.Invite> family(@RequestAttribute Actor actor,@PathVariable long id,
                                         @Valid @RequestBody AccessService.Family data) {
        return Api.ok(service.family(actor,id,data));
    }

    @PostMapping("/access/{account}/invite")
    Api<CredentialService.Invite> resend(@RequestAttribute Actor actor,@PathVariable long id,@PathVariable long account,
                                         @Valid @RequestBody Checked data) {
        return Api.ok(service.resend(actor,id,account));
    }

    @PostMapping("/access/{account}")
    Api<Void> change(@RequestAttribute Actor actor,@PathVariable long id,@PathVariable long account,
                     @Valid @RequestBody Scope data) {
        service.change(actor,id,account,data.scope(),false,data.accessVersion());
        return Api.done();
    }

    @PostMapping("/access/{account}/unlink")
    Api<Void> unlink(@RequestAttribute Actor actor,@PathVariable long id,@PathVariable long account,
                     @Valid @RequestBody Unlink data) {
        service.change(actor,id,account,"NONE",true,data.accessVersion());
        return Api.done();
    }
}
