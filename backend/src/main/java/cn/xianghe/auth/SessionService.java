package cn.xianghe.auth;

import cn.xianghe.common.BizException;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import jakarta.servlet.http.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class SessionService {
    private final AccountMapper accounts;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String fallback = encoder.encode(java.util.UUID.randomUUID().toString());

    public SessionService(AccountMapper accounts) { this.accounts = accounts; }

    private Actor actor(Account account) {
        var site = accounts.site(account.siteId);
        return new Actor(account.id, account.username, account.name, account.role, account.siteId,
                site.name(), site.phone(), account.supervisor && account.role.equals("admin"), account.personId);
    }

    public Actor login(HttpServletRequest request, String username, String password) {
        Account account = accounts.selectOne(new QueryWrapper<Account>().eq("username", username.trim()));
        boolean valid = encoder.matches(password, account == null ? fallback : account.passwordHash);
        if (!valid || account == null || !account.active) {
            throw new BizException(401, "账号或密码有误，或该账号已停用");
        }
        logout(request);
        HttpSession session = request.getSession(true);
        session.setAttribute("user", account.id);
        session.setAttribute("epoch", account.sessionEpoch);
        return actor(account);
    }

    public Actor current(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute("user") instanceof Long user) {
            var account = accounts.selectById(user);
            if (account != null && account.active && Integer.valueOf(account.sessionEpoch).equals(session.getAttribute("epoch"))) {
                return actor(account);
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
