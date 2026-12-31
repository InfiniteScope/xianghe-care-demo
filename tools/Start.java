import java.nio.file.*;
import java.util.Arrays;

/** 用 JDK 17 的单文件模式启动，适用于 Windows 和 macOS。 */
class Start {
    public static void main(String[] args) throws Exception {
        Path jar = Path.of("xianghe.jar");
        boolean packaged = Files.isRegularFile(jar);
        if (!packaged) jar = Path.of("backend","target","xianghe-0.5.0.jar");
        if (!Files.isRegularFile(jar)) throw new IllegalStateException("请先构建应用或使用完整运行包");
        var java = Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
        var command = new ProcessBuilder(java.toString(), "-Dfile.encoding=UTF-8", "-jar", jar.toString()).inheritIO();
        var env = command.environment();
        String database = env.getOrDefault("DB_NAME","");
        boolean test = "xianghe_test".equals(database);
        if (!test && !"xianghe_v05".equals(database))
            throw new IllegalArgumentException("本机启动请设置 DB_NAME=xianghe_v05，隔离回归使用 xianghe_test");
        env.putIfAbsent("APP_PORT", test ? "18080" : packaged ? "8080" : "18089");
        String cookie = test ? "XHSESSION05TEST" : "18088".equals(env.get("APP_PORT")) ? "XHSESSION05PREVIEW" : "XHSESSION05";
        env.putIfAbsent("SERVER_SERVLET_SESSION_COOKIE_NAME", cookie);
        if (env.getOrDefault("DB_PASSWORD","").isBlank()) {
            var terminal = System.console();
            if (terminal == null) throw new IllegalArgumentException("请在终端启动，或设置 DB_PASSWORD");
            char[] value = terminal.readPassword("输入本机 MySQL 用户 %s 的口令（不回显）%n",env.getOrDefault("DB_USER","xianghe"));
            if (value == null || value.length == 0) throw new IllegalArgumentException("缺少数据库口令");
            env.put("DB_PASSWORD",new String(value));
            Arrays.fill(value, ' ');
        }
        Path directory = Path.of(".local","v05").toAbsolutePath();
        env.putIfAbsent("XH_DEMO_USERS",directory.resolve("users.properties").toString());
        env.putIfAbsent("XH_DEMO_EXTRA",directory.resolve(test ? "test-sample-users.properties" : "sample-users.properties").toString());
        System.out.println("启动完成后访问 http://127.0.0.1:" + env.get("APP_PORT") + "/");
        System.out.println("本机模拟账号见 " + env.get("XH_DEMO_USERS"));
        var service = command.start();
        Runtime.getRuntime().addShutdownHook(new Thread(service::destroy));
        System.exit(service.waitFor());
    }
}
