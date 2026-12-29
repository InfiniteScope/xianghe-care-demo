package cn.xianghe.auth;

import cn.xianghe.common.BizException;
import java.util.LinkedHashMap;
import java.util.Locale;

/** 单进程按账号限速，限制内存占用。多实例部署前需换用统一的计数服务。 */
final class Attempts {
    private record Window(long until,int count) {}
    private final LinkedHashMap<String,Window> windows = new LinkedHashMap<>();

    synchronized void begin(String username) {
        String key = username.toLowerCase(Locale.ROOT);
        long now = System.nanoTime();
        Window state = windows.get(key);
        if (state == null || now >= state.until()) state = new Window(now + 60_000_000_000L,0);
        if (state.count()>=8) throw new BizException(429,"操作过于频繁，请一分钟后重试");
        windows.put(key,new Window(state.until(),state.count()+1));
        if (windows.size()>8192) windows.remove(windows.keySet().iterator().next());
    }

    synchronized void success(String username) { windows.remove(username.toLowerCase(Locale.ROOT)); }
}
