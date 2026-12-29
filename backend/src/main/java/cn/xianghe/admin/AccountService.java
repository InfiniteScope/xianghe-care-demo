package cn.xianghe.admin;

import cn.xianghe.auth.*;
import cn.xianghe.common.ActivityMapper;
import cn.xianghe.stay.*;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static cn.xianghe.common.BizException.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
public class AccountService {
    private final AccountMapper accounts;
    private final CredentialMapper credentials;
    private final CredentialService invitations;
    private final StayMapper stays;
    private final AccessMapper access;
    private final ActivityMapper audit;
    private final TesterAccess tester;

    public AccountService(AccountMapper accounts,CredentialMapper credentials,CredentialService invitations,
                          StayMapper stays,AccessMapper access,ActivityMapper audit,TesterAccess tester) {
        this.tester=tester;
        this.accounts=accounts;
        this.credentials=credentials;
        this.invitations=invitations;
        this.stays=stays;
        this.access=access;
        this.audit=audit;
    }

    public List<CredentialMapper.Managed> list(Actor actor) {
        actor.require("admin");
        return credentials.list(actor.siteId());
    }

    private void verifyOperator(Actor actor) {
        actor.require("admin");
        var operator=accounts.lock(actor.siteId(),actor.id());
        if (operator==null || !operator.active || !operator.activated || !"admin".equals(operator.role)) throw denied();
    }

    private Account target(Actor actor,long id) {
        verifyOperator(actor);
        if (actor.id()==id) throw denied();
        var account=accounts.lock(actor.siteId(),id);
        if (account==null) throw missing();
        tester.requireMutable(account);
        return account;
    }

    private void validate(String role,boolean supervisor) {
        if (!List.of("admin","desk","care").contains(role) || (supervisor && !"admin".equals(role)))
            throw invalid("请核对员工岗位与主管授权");
    }

    private void unassigned(Actor actor,long id) {
        if (stays.assigned(actor.siteId(),id)!=0) throw conflict("员工仍有在住分工，请先完成交接");
    }

    public CredentialService.Invite create(Actor actor,String name,String username,String role,boolean supervisor) {
        verifyOperator(actor);
        validate(role,supervisor);
        var account=invitations.create(actor,name,username,role,supervisor,null);
        credentials.assign(actor.siteId(),account.id,role,supervisor,actor.id());
        audit.log(actor,"新建员工",username+" · "+role+(supervisor ? " 兼主管" : ""));
        return invitations.invite(actor,account);
    }

    public CredentialService.Invite invite(Actor actor,long id) {
        var account=target(actor,id);
        if ("family".equals(account.role)) access.closeAccount(actor.siteId(),id,actor.id(),"账号重置");
        return invitations.invite(actor,account);
    }

    public void staffStatus(Actor actor,long id,boolean active) {
        var account=target(actor,id);
        if (!List.of("desk","care").contains(account.role)) throw denied();
        setStatus(actor,account,active);
    }

    public void status(Actor actor,long id,boolean active) {
        setStatus(actor,target(actor,id),active);
    }

    private void setStatus(Actor actor,Account account,boolean active) {
        long id=account.id;
        if (account.active==active) return;
        if (!active) {
            unassigned(actor,id);
            credentials.clear(actor.siteId(),id);
            if ("family".equals(account.role)) access.closeAccount(actor.siteId(),id,actor.id(),"账号停用");
        }
        accounts.setStatus(actor.siteId(),id,active);
        audit.log(actor,active ? "启用账号" : "停用账号",account.name+" · "+account.username);
    }

    public void position(Actor actor,long id,String role,boolean supervisor) {
        var account=target(actor,id);
        if (!List.of("admin","desk","care").contains(account.role)) throw denied();
        validate(role,supervisor);
        if (account.role.equals(role) && supervisor==account.supervisor) return;
        unassigned(actor,id);
        long site=actor.siteId();
        credentials.end(site,id);
        credentials.assign(site,id,role,supervisor,actor.id());
        credentials.position(site,id,role,supervisor);
        audit.log(actor,"调整岗位",account.username+" · "+account.role+" → "+role+(supervisor?" 兼主管":""));
    }

    public void revoke(Actor actor,long id) {
        var account=target(actor,id);
        credentials.revoke(actor.siteId(),id);
        audit.log(actor,"强制下线",account.username+" · 全部会话");
    }
}
