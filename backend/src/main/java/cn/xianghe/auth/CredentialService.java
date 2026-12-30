package cn.xianghe.auth;

import cn.xianghe.common.ActivityMapper;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static cn.xianghe.common.BizException.*;

@Service
public class CredentialService {
    public record Invite(String username,String code,LocalDateTime expiresAt) {}
    private final CredentialMapper credentials;
    private final AccountMapper accounts;
    private final ActivityMapper audit;
    private final TesterAccess tester;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();
    private final Attempts activation = new Attempts();
    private final Attempts changes = new Attempts();

    public CredentialService(CredentialMapper credentials, AccountMapper accounts, ActivityMapper audit, TesterAccess tester) {
        this.tester = tester;
        this.credentials = credentials;
        this.accounts = accounts;
        this.audit = audit;
    }

    public static final String USERNAME = "[a-zA-Z][a-zA-Z0-9._-]{3,31}";

    @Transactional(propagation=Propagation.MANDATORY)
    public Account create(Actor actor,String name,String username,String role,boolean supervisor,Long personId) {
        boolean client = role.equals("elder") || role.equals("family");
        actor.require(client ? "desk" : "admin");
        if ("tester".equalsIgnoreCase(username)) throw invalid("该账号名已保留，请另选账号");
        Account account = new Account();
        account.siteId = actor.siteId();
        account.username = username;
        account.name = name.strip();
        account.personId = personId;
        account.role = role;
        account.supervisor = supervisor;
        account.activated = false;
        account.active = true;
        // No account has a usable password before activation, even in a shared demo.
        account.passwordHash = encoder.encode(UUID.randomUUID().toString());
        credentials.create(account);
        return account;
    }

    /** Called while admission owns the person row. Never change an existing account or invitation. */
    @Transactional(propagation=Propagation.MANDATORY)
    public void prepareElder(Actor actor,long person,String name) {
        actor.require("desk");
        long site=actor.siteId();
        if (credentials.elderExists(site,person)>0) return;
        // Manual usernames start with a letter. The global unique key also protects concurrent allocations.
        for (int attempt=0;attempt<5;attempt++) {
            String username=Integer.toString(100_000_000+random.nextInt(900_000_000));
            try {
                create(actor,name,username,"elder",false,person);
            } catch (DuplicateKeyException collision) {
                if (credentials.elderExists(site,person)>0) return;
                continue;
            }
            audit.log(actor,"预建长者账号","档案 "+person+" · 本人核验后发码");
            return;
        }
        throw conflict("暂未能分配长者账号，本次入住未办成，请重新提交");
    }

    private String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public Invite invite(Actor actor, Account target) {
        actor.require("desk","admin");
        if (actor.siteId()!=target.siteId || actor.id()==target.id) throw denied();
        tester.requireMutable(target);
        if (!target.active) throw conflict("账号已停用，请先启用");
        if (actor.is("desk") && target.resetPending) throw conflict("账号正在重置，请由院方管理员重发");
        if (actor.is("desk") && (target.activated || !List.of("elder","family").contains(target.role))) throw denied();
        byte[] token = new byte[24];
        random.nextBytes(token);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(token);
        LocalDateTime expiry = LocalDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0).plusHours(24);
        credentials.pending(target.siteId,target.id);
        credentials.clear(target.siteId,target.id);
        credentials.issue(target.siteId,target.id,digest(code),actor.id(),expiry);
        audit.log(actor,target.activated ? "重置账号" : "发出邀请",target.name+" · "+target.username);
        return new Invite(target.username,code,expiry);
    }

    private String encode(String username,String password) {
        if (password.codePointCount(0,password.length())<12 || password.getBytes(StandardCharsets.UTF_8).length>72
                || password.isBlank() || password.equalsIgnoreCase(username) || password.chars().distinct().count()<4)
            throw invalid("请设置至少 12 个字符、最多 72 字节的独立密码，避免重复字符或账号名");
        return encoder.encode(password);
    }

    @Transactional
    public void activate(String username,String code,String password) {
        activation.begin(username);
        Account target = credentials.lockUsername(username);
        if (target==null || !target.active || target.activated || credentials.valid(target.siteId,target.id,digest(code))!=1)
            throw invalid("账号或激活码无效、已使用或已过期，请联系发放人");
        credentials.password(target.siteId,target.id,encode(target.username,password));
        credentials.clear(target.siteId,target.id);
        credentials.activated(target.siteId,target.id);
        activation.success(username);
    }

    @Transactional
    public void change(Actor actor,String original,String password) {
        if (actor.testMode()) throw denied();
        changes.begin(actor.username());
        var target=accounts.lock(actor.siteId(),actor.id());
        if (target==null || !target.active || !target.activated || !encoder.matches(original,target.passwordHash))
            throw invalid("原密码不正确");
        tester.requireMutable(target);
        if (encoder.matches(password,target.passwordHash)) throw invalid("新密码与原密码相同");
        credentials.password(actor.siteId(),actor.id(),encode(actor.username(),password));
        credentials.clear(actor.siteId(),actor.id());
        audit.log(actor,"修改密码","本人修改，所有会话已失效");
        changes.success(actor.username());
    }
}
