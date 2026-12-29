import java.nio.file.*;
import java.util.Arrays;

/** 用 JDK 17 的单文件模式启动，适用于 Windows 和 macOS。 */
class Start {
    public static void main(String[] args) throws Exception {
        Path jar = Path.of("xianghe.jar");
        if (!Files.isRegularFile(jar)) jar = Path.of("backend","target","xianghe-0.3.0.jar");
        if (!Files.isRegularFile(jar)) throw new IllegalStateException("请先构建应用或使用完整运行包");
        var java = Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
        var command = new ProcessBuilder(java.toString(), "-Dfile.encoding=UTF-8", "-jar", jar.toString()).inheritIO();
        var env = command.environment();
        if (env.getOrDefault("DB_PASSWORD","").isBlank()) {
            var terminal = System.console();
            if (terminal == null) throw new IllegalArgumentException("请在终端启动，或设置 DB_PASSWORD");
            char[] value = terminal.readPassword("输入本机 MySQL 用户 %s 的口令（不回显）%n",env.getOrDefault("DB_USER","xianghe"));
            if (value == null || value.length == 0) throw new IllegalArgumentException("缺少数据库口令");
            env.put("DB_PASSWORD",new String(value));
            Arrays.fill(value, ' ');
        }
        env.putIfAbsent("XH_DEMO_USERS",Path.of(".local","users.properties").toAbsolutePath().toString());
        env.putIfAbsent("XH_DEMO_EXTRA",Path.of(".local","sample-users.properties").toAbsolutePath().toString());
        System.out.println("启动完成后访问 http://127.0.0.1:" + env.getOrDefault("APP_PORT","8080") + "/");
        System.out.println("本机模拟账号见 " + env.get("XH_DEMO_USERS"));
        var service = command.start();
        Runtime.getRuntime().addShutdownHook(new Thread(service::destroy));
        System.exit(service.waitFor());
    }
}
