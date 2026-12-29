package cn.xianghe.auth;

import cn.xianghe.common.BizException;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import jakarta.servlet.http.*;
import java.util.List;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class SessionService {
    public record Choice(long id,String username,String name,String role,String siteName,boolean supervisor,
                         List<AccountMapper.Link> links) {}
    private final Attempts attempts = new Attempts();
    private final AccountMapper accounts;
    private final TesterAccess tester;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String fallback = encoder.encode(java.util.UUID.randomUUID().toString());

    public SessionService(AccountMapper accounts, TesterAccess tester) {
        this.accounts = accounts;
        this.tester = tester;
    }

    private Actor actor(Account account, boolean testMode) {
        var site = accounts.site(account.siteId);
        return new Actor(account.id, account.username, account.name, account.role, account.siteId,
                site.name(), site.phone(), account.supervisor && account.role.equals("admin"), testMode, account.personId);
    }

    public Actor login(HttpServletRequest request, String username, String password) {
        String login = username.trim();
        attempts.begin(login);
        if ("tester".equalsIgnoreCase(login)) {
            boolean allowed = tester.permits(request);
            if (encoder.matches(password, allowed ? tester.hash() : fallback) && allowed) {
                var choices = available();
                // 初次进入采用长者视角，前端直接打开身份选择器。
                Account first = choices.stream().filter(a -> "elder".equals(a.username)).findFirst()
                        .orElseGet(() -> choices.isEmpty() ? null : choices.get(0));
                if (first != null) {
                    attempts.success(login);
                    return establish(request, first, true);
                }
            }
        } else {
            Account account = accounts.selectOne(new QueryWrapper<Account>().eq("username", login));
            if (encoder.matches(password, account == null ? fallback : account.passwordHash)
                    && account != null && account.active && account.activated) {
                attempts.success(login);
                accounts.touch(account.siteId,account.id);
                return establish(request, account, false);
            }
        }
        throw new BizException(401, "账号或密码有误，或该账号已停用");
    }

    private List<Account> available() {
        return accounts.selectList(new QueryWrapper<Account>().select("id", "username", "site_id", "role",
                "name", "active", "activated", "person_id", "supervisor", "session_epoch")
                .eq("site_id", 1).eq("active", true).eq("activated",true).orderByAsc("id"))
                .stream().filter(DemoAccounts::eligible).toList();
    }

    public List<Choice> choices(Actor actor) {
        if (!actor.testMode()) throw BizException.denied();
        var links = accounts.links(actor.siteId()).stream()
                .collect(java.util.stream.Collectors.groupingBy(AccountMapper.Link::accountId));
        return available().stream().map(a -> new Choice(a.id,a.username,a.name,a.role,actor.siteName(),
                a.supervisor && a.role.equals("admin"),links.getOrDefault(a.id,List.of()))).toList();
    }

    public Actor switchAccount(HttpServletRequest request, Actor actor, String username) {
        if (!actor.testMode() || !tester.permits(request)) throw BizException.denied();
        var selected = available().stream().filter(a -> a.username.equals(username)).findFirst()
                .orElseThrow(() -> new BizException(403, "该模拟账号不可用，请重新选择"));
        return establish(request, selected, true);
    }

    private Actor establish(HttpServletRequest request, Account account, boolean testMode) {
        Actor identity = actor(account, testMode);
        logout(request);
        HttpSession session = request.getSession(true);
        session.setAttribute("user", account.id);
        session.setAttribute("epoch", account.sessionEpoch);
        if (testMode) session.setAttribute("testMode", true);
        return identity;
    }

    public Actor current(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute("user") instanceof Long user) {
            var account = accounts.selectById(user);
            boolean testMode = Boolean.TRUE.equals(session.getAttribute("testMode"));
            if (account != null && account.active && account.activated && Integer.valueOf(account.sessionEpoch).equals(session.getAttribute("epoch"))
                    && (!testMode || (tester.permits(request) && DemoAccounts.eligible(account)))) {
                return actor(account, testMode);
            }
            session.invalidate();
        }
        throw new BizException(401, "请重新登录");
    }

    public void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
    }
}
