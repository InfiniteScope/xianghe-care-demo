package cn.xianghe.auth;

import cn.xianghe.common.Api;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class SessionController {
    record Credentials(@NotBlank @Size(max=40) String username, @NotBlank @Size(max=64) String password) {}
    private final SessionService sessions;
    public SessionController(SessionService sessions) { this.sessions = sessions; }

    @PostMapping("/login")
    Api<Actor> login(HttpServletRequest request, @Valid @RequestBody Credentials input) {
        return Api.ok(sessions.login(request, input.username(), input.password()));
    }

    @GetMapping("/me")
    Api<Actor> me(@RequestAttribute Actor actor) { return Api.ok(actor); }

    @PostMapping("/logout")
    Api<Void> logout(HttpServletRequest request) {
        sessions.logout(request);
        return Api.done();
    }
}
