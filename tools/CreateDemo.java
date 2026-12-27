import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

// 只在本机生成虚构账号的独立口令，不覆盖已有文件。使用 java tools/CreateDemo.java 执行。
class CreateDemo {
    public static void main(String[] args) throws Exception {
        Path dir = Files.createDirectories(Path.of(".local"));
        Path file = dir.resolve("users.properties");
        var rng = new SecureRandom();
        StringBuilder content = new StringBuilder();
        for (String user : "desk desk2 admin elder family care care2 care3 care4 care5 care6 care7 care8".split(" ")) {
            byte[] bytes = new byte[10];
            rng.nextBytes(bytes);
            content.append(user).append('=').append(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)).append('\n');
        }
        Files.writeString(file, content, StandardCharsets.US_ASCII, StandardOpenOption.CREATE_NEW);
        if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(file, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        }
        System.out.println("本机演示口令已生成于 " + file.toAbsolutePath() + "，勿提交或公开。");
    }
}
