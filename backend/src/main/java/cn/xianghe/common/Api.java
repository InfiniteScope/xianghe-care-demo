package cn.xianghe.common;

public record Api<T>(int code, String message, T data) {
    public static <T> Api<T> ok(T data) { return new Api<>(0, "成功", data); }
    public static Api<Void> done() { return ok(null); }
}
