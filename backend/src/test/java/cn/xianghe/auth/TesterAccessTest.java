package cn.xianghe.auth;

import cn.xianghe.common.BizException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TesterAccessTest {
    private static final String IP = "127.0.0.1";
    private static final String DB = "jdbc:mysql://127.0.0.1:3306/xianghe_test"
            + "?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8";
    private final String password = UUID.randomUUID().toString();
    private final String hash = new BCryptPasswordEncoder(4).encode(password);
    private final TesterAccess gate = new TesterAccess(hash, IP, DB, "", false);
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @Test void requiresOptInAndDirectLocalRequest() {
        assertTrue(gate.permits(request));
        assertTrue(new TesterAccess(hash, IP, DB.replace("_test","_v05"), "", false).permits(request));
        assertFalse(new TesterAccess(hash, IP, DB.replace("_test","_v04"), "", false).permits(request));
        assertFalse(new TesterAccess(hash, IP, DB.replace("_test","_v03"), "", false).permits(request));
        assertFalse(new TesterAccess("", IP, DB, "", false).permits(request));
        assertFalse(new TesterAccess(hash, "0.0.0.0", DB, "", false).permits(request));
        assertFalse(new TesterAccess(hash, IP, DB.replace("_test",""), "", false).permits(request));
        assertFalse(new TesterAccess(hash, IP, DB.replace(IP,"database"), "", false).permits(request));
        request.setServerName("example.test");
        assertFalse(gate.permits(request));
        request.setServerName(IP);
        request.setRemoteAddr("192.0.2.2");
        assertFalse(gate.permits(request));
        request.setRemoteAddr(IP);
        request.addHeader("X-Forwarded-For","127.0.0.1");
        assertFalse(gate.permits(request));
    }

    private static final String TRIAL = DB.replace("_test","_trial_v050");
    private static final String HOST = "care.example.test";
    @Test void trialRequiresItsOwnDatabaseAndTrustedHttpsProxy() {
        var trial = new TesterAccess(hash, IP, TRIAL, HOST, true);
        assertFalse(trial.permits(request));
        request.setServerName(HOST);
        request.addHeader("X-Forwarded-For","192.0.2.5");
        request.addHeader("X-Real-IP","192.0.2.5");
        assertFalse(trial.permits(request));
        request.addHeader("X-Forwarded-Proto","https");
        assertTrue(trial.permits(request));
        assertFalse(gate.permits(request));
        assertFalse(new TesterAccess(hash, IP, TRIAL, HOST, false).permits(request));
        assertFalse(new TesterAccess(hash, IP, TRIAL, "", true).permits(request));
        assertFalse(new TesterAccess(hash, IP, TRIAL, "other.example.test", true).permits(request));
        assertFalse(new TesterAccess(hash, IP, DB, HOST, true).permits(request));
        assertFalse(new TesterAccess(hash, IP, TRIAL.replace("_trial_v050","_trial_v040"), HOST, true).permits(request));
        assertFalse(new TesterAccess("", IP, TRIAL, HOST, true).permits(request));
        request.setRemoteAddr("192.0.2.5");
        assertFalse(trial.permits(request));
        request.setRemoteAddr(IP);
        request.addHeader("Forwarded","for=192.0.2.5");
        assertFalse(trial.permits(request));
    }

    @Test void sharedLoginsRemainAvailableEvenWhenTesterIsDisabled() {
        var trial = new TesterAccess("", IP, TRIAL, "", true);
        for (String user : DemoAccounts.USERS) {
            var shared = account(1,user,DemoAccounts.role(user));
            assertEquals(403,assertThrows(BizException.class,()->trial.requireMutable(shared)).status);
            assertDoesNotThrow(()->gate.requireMutable(shared));
        }
        assertDoesNotThrow(()->trial.requireMutable(account(100,"newstaff","care")));
    }

    private Account account(long id, String username, String role) {
        var a = new Account();
        a.id = id;
        a.username = username;
        a.role = role;
        a.siteId = 1;
        a.active = true;
        a.name = username;
        return a;
    }

    @Test void onlyActivatedLocalAccountsCanBeSelectedAndOldSessionExpires() {
        var mapper = mock(AccountMapper.class);
        var service = new SessionService(mapper, gate);
        var elder = account(12, "elder", "elder");
        var desk = account(1, "desk", "desk");
        var otherSite = account(11, "admin", "admin");
        otherSite.siteId = 2;
        var disabled = account(3, "care", "care");
        disabled.active = false;
        var pending = account(4, "care2", "care");
        pending.activated = false;
        when(mapper.selectList(any())).thenReturn(List.of(otherSite, disabled,
                pending, account(43,"newfamily","family"), desk, elder));
        when(mapper.selectById(1L)).thenReturn(desk);
        when(mapper.site(1L)).thenReturn(new AccountMapper.Site("模拟院","0"));

        assertEquals(401, assertThrows(BizException.class, () -> service.login(request,"tester","")).status);
        assertNull(request.getSession(false));
        Actor actor = service.login(request,"tester",password);
        assertEquals("elder", actor.role());
        assertTrue(actor.testMode());
        var oldSession = (MockHttpSession) request.getSession();
        assertEquals(List.of("newfamily","desk","elder"),service.choices(actor).stream().map(SessionService.Choice::username).toList());
        for (String unavailable : List.of("admin","care","care2","family","other","tester")) {
            assertEquals(403, assertThrows(BizException.class,
                    () -> service.switchAccount(request,actor,unavailable)).status);
        }
        assertFalse(oldSession.isInvalid());
        var next = service.switchAccount(request,actor,"desk");
        assertTrue(oldSession.isInvalid());
        assertEquals(next,service.current(request));
        assertEquals("desk",next.role());
        assertEquals(403,assertThrows(BizException.class,() -> next.require("admin")).status);
        desk.sessionEpoch++;
        assertEquals(401,assertThrows(BizException.class,() -> service.current(request)).status);
    }
}
