package cn.xianghe.auth;

import cn.xianghe.common.BizException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public final class TesterAccess {
    private final String hash;
    private final boolean direct;
    private final boolean trialDatabase;
    private final String trialHost;

    TesterAccess(@Value("${xianghe.tester-hash:}") String hash,
                 @Value("${server.address}") String bind,
                 @Value("${spring.datasource.url}") String database,
                 @Value("${xianghe.trial-host:}") String host,
                 @Value("${server.servlet.session.cookie.secure:false}") boolean secureCookie) {
        this.hash = hash;
        boolean loopback = "127.0.0.1".equals(bind);
        direct = loopback && host.isBlank()
                && database.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/xianghe_(v04|test)[?].*");
        trialDatabase = database.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/xianghe_trial_v040[?].*");
        trialHost = loopback && trialDatabase && secureCookie && host.matches("[a-z0-9-]+([.][a-z0-9-]+)+")
                && !host.equals("127.0.0.1") ? host : "";
    }

    boolean permits(HttpServletRequest request) {
        if (hash.isBlank() || !"127.0.0.1".equals(request.getRemoteAddr())
                || request.getHeader("Forwarded") != null || request.getHeader("X-Forwarded-Host") != null) return false;
        // 共享试用站仅信任本机反代覆写的固定 Host、协议和客户端地址。普通实例不走此分支。
        if (!trialHost.isEmpty()) {
            String client = request.getHeader("X-Real-IP");
            return trialHost.equals(request.getServerName()) && "https".equals(request.getHeader("X-Forwarded-Proto"))
                    && client != null && !client.isBlank() && client.equals(request.getHeader("X-Forwarded-For"));
        }
        return direct && ("127.0.0.1".equals(request.getServerName()) || "localhost".equals(request.getServerName()))
                && request.getHeader("X-Real-IP") == null && request.getHeader("X-Forwarded-For") == null
                && request.getHeader("X-Forwarded-Proto") == null;
    }

    public void requireMutable(Account account) {
        if (trialDatabase && account.siteId == 1 && DemoAccounts.USERS.contains(account.username))
            throw new BizException(403, "共享试用站保留此演示账号，请使用新建的练习账号测试账号管理");
    }

    String hash() { return hash; }
}
