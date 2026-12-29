package cn.xianghe.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Arrays;
import static cn.xianghe.common.BizException.denied;

public record Actor(long id, String username, String name, String role, long siteId, String siteName,
                    String phone, boolean supervisor, boolean testMode, @JsonIgnore Long personId) {
    public void require(String... allowed) {
        if (!Arrays.asList(allowed).contains(role)) throw denied();
    }
    public boolean is(String target) { return target.equals(role); }
}
