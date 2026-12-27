package cn.xianghe.common;

public class BizException extends RuntimeException {
    public final int status;
    public BizException(int status, String message) {
        super(message);
        this.status = status;
    }
    public static BizException missing() { return new BizException(404, "未找到该院区内的资料"); }
    public static BizException conflict(String message) { return new BizException(409, message); }
    public static BizException denied() { return new BizException(403, "当前身份没有此操作权限"); }
    public static BizException invalid(String message) { return new BizException(400, message); }
}
