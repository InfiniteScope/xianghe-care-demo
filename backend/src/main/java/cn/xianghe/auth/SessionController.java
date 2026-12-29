package cn.xianghe.auth;

import cn.xianghe.common.Api;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class SessionController {
    record Credentials(@NotBlank @Size(max=40) String username, @NotBlank @Size(max=64) String password) {}
    record Selection(@NotBlank @Size(max=40) String username) {}
    record Activation(@NotBlank @Size(max=40) String username,@NotBlank @Size(max=64) String code,
                      @NotBlank @Size(max=64) String password) {}
    record Change(@NotBlank @Size(max=64) String original,@NotBlank @Size(max=64) String password) {}
    private final CredentialService credentials;
    private final SessionService sessions;
    public SessionController(SessionService sessions, CredentialService credentials) {
        this.sessions=sessions;
        this.credentials=credentials;
    }

    @PostMapping("/activate")
    Api<Void> activate(@Valid @RequestBody Activation input) {
        credentials.activate(input.username().strip(),input.code().strip(),input.password());
        return Api.done();
    }

    @PostMapping("/password")
    Api<Void> change(@RequestAttribute Actor actor,HttpServletRequest request,@Valid @RequestBody Change input) {
        credentials.change(actor,input.original(),input.password());
        sessions.logout(request);
        return Api.done();
    }

    @PostMapping("/login")
    Api<Actor> login(HttpServletRequest request, @Valid @RequestBody Credentials input) {
        return Api.ok(sessions.login(request, input.username(), input.password()));
    }

    @GetMapping("/me")
    Api<Actor> me(@RequestAttribute Actor actor) { return Api.ok(actor); }

    @GetMapping("/tester/accounts")
    Api<List<SessionService.Choice>> choices(@RequestAttribute Actor actor) {
        return Api.ok(sessions.choices(actor));
    }

    @PostMapping("/tester/switch")
    Api<Actor> switchAccount(HttpServletRequest request, @RequestAttribute Actor actor,
                             @Valid @RequestBody Selection selection) {
        return Api.ok(sessions.switchAccount(request, actor, selection.username()));
    }

    @PostMapping("/logout")
    Api<Void> logout(HttpServletRequest request) {
        sessions.logout(request);
        return Api.done();
    }
}
