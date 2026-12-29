package cn.xianghe.auth;

import java.util.List;

/** 本机模拟库的固定账号。列表顺序对应初始化时分配的主键。 */
public final class DemoAccounts {
    private DemoAccounts() {}

    public static final List<String> USERS = List.of("desk", "desk2", "care", "care2", "care3",
            "care4", "care5", "care6", "care7", "care8", "admin", "elder", "family");

    public static String role(String username) { return username.replaceAll("[0-9]", ""); }

    static boolean eligible(Account account) {
        return account != null && account.active && account.activated && account.siteId == 1
                && List.of("desk","care","admin","elder","family").contains(account.role);
    }
}
