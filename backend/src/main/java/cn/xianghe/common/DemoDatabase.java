package cn.xianghe.common;

import java.util.regex.Pattern;

/** 启动检查和测试入口共用同一组模拟库。仅识别应用生成的单机 JDBC 地址。 */
public enum DemoDatabase {
    LOCAL, TEST, TRIAL, UNKNOWN;

    private static final Pattern URL = Pattern.compile(
            "jdbc:mysql://127[.]0[.]0[.]1:([1-9][0-9]{0,4})/([a-z0-9_]+)"
            + "[?]connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8");

    public static DemoDatabase from(String url) {
        var target = URL.matcher(url);
        if (!target.matches() || Integer.parseInt(target.group(1)) > 65535) return UNKNOWN;
        return switch (target.group(2)) {
            case "xianghe_v05" -> LOCAL;
            case "xianghe_test" -> TEST;
            case "xianghe_trial_v050" -> TRIAL;
            default -> UNKNOWN;
        };
    }

    public static boolean validTrialHost(String host) {
        return host.matches("[a-z0-9-]+([.][a-z0-9-]+)*[.][a-z]{2,}");
    }
}
