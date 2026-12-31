package cn.xianghe.stay;

import cn.xianghe.auth.*;
import cn.xianghe.common.ActivityMapper;
import java.util.List;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static cn.xianghe.common.BizException.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
public class AccessService {
    public record Family(@NotBlank @Pattern(regexp=CredentialService.USERNAME) String username,
                         @NotBlank @Size(max=40) String name,@NotBlank @Size(max=16) String kinship,
                         @NotNull Boolean existing,@NotNull @AssertTrue Boolean verified) {}
    public record Access(AccessMapper.Linked elder,List<AccessMapper.Linked> families) {}
    private final StayService stays;
    private final AccountMapper accounts;
    private final CredentialMapper users;
    private final AccessMapper access;
    private final CredentialService credentials;
    private final ActivityMapper log;

    public AccessService(StayService stays,AccountMapper accounts,CredentialMapper users,AccessMapper access,
                         CredentialService credentials,ActivityMapper log) {
        this.stays=stays;
        this.accounts=accounts;
        this.users=users;
        this.access=access;
        this.credentials=credentials;
        this.log=log;
    }

    private StayMapper.Link current(Actor actor,long id) {
        actor.require("desk");
        return stays.lockActive(actor.siteId(),id);
    }

    public Access summary(Actor actor,long id) {
        var stay=current(actor,id);
        return new Access(access.elder(actor.siteId(),stay.personId()),access.families(actor.siteId(),stay.personId(),id));
    }

    public CredentialService.Invite elder(Actor actor,long id,String username) {
        var stay=current(actor,id);
        if (access.elder(actor.siteId(),stay.personId())!=null) throw conflict("长者已有账号，请查看原账号");
        var target=credentials.create(actor,stay.name(),username,"elder",false,stay.personId());
        return credentials.invite(actor,target);
    }

    public CredentialService.Invite family(Actor actor,long id,Family data) {
        var stay=current(actor,id);
        long site=actor.siteId();
        Account target;
        if (data.existing()) {
            target=users.atSite(site,data.username());
            if (target==null || !"family".equals(target.role) || !target.active || !target.activated
                    || !target.name.equals(data.name().strip())) throw invalid("请核对本院已激活家属的账号和姓名");
            if (access.related(site,stay.personId(),target.id)>0) throw conflict("家属已关联，请勿重复添加");
        } else target=credentials.create(actor,data.name(),data.username(),"family",false,null);
        access.link(site,stay.personId(),target.id,data.kinship().strip(),actor.id());
        log.log(actor,"核验家属关系","入住 "+id+" · 账号 "+target.username+" · 尚未授权");
        return data.existing() ? null : credentials.invite(actor,target);
    }

    private Account related(Actor actor, StayMapper.Link stay,long account) {
        var target=accounts.lock(actor.siteId(),account);
        if (target==null) throw missing();
        boolean self="elder".equals(target.role) && Long.valueOf(stay.personId()).equals(target.personId);
        if (!self && !("family".equals(target.role) && access.related(actor.siteId(),stay.personId(),account)>0))
            throw missing();
        return target;
    }

    public CredentialService.Invite resend(Actor actor,long id,long account) {
        return credentials.invite(actor,related(actor,current(actor,id),account));
    }

    public void change(Actor actor,long id,long account,String scope,boolean unlink,long version) {
        var stay=current(actor,id);
        var target=related(actor,stay,account);
        if (!"family".equals(target.role)) throw missing();
        long site=actor.siteId();
        boolean enable=!"NONE".equals(scope);
        if (enable && (!target.active || !target.activated)) throw conflict("家属账号未激活或已停用");
        if (access.claim(site,stay.personId(),account,version)!=1)
            throw conflict("授权已变更，本次操作未保存。请重新核对长者意愿。");
        String reason=unlink ? "解除关系" : enable ? "调整范围" : "前台撤销";
        access.close(site,id,account,actor.id(),reason);
        if (unlink) access.unlink(site,stay.personId(),account);
        else if (enable) access.grant(site,id,account,scope,actor.id());
        log.log(actor,unlink ? "解除家属关系" : enable ? "核验授权" : "关闭共享",
                "入住 "+id+" · "+target.username+" · "+switch(scope) {
                    case "CARE" -> "档案和护理摘要";
                    case "PROFILE" -> "基本档案";
                    default -> "无权查看";
                });
    }
}
