package cn.xianghe.common;

import org.springframework.dao.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.slf4j.LoggerFactory;

@RestControllerAdvice
class Errors {
    private ResponseEntity<Api<Void>> error(int status, String reason) {
        return ResponseEntity.status(status).body(new Api<>(status, reason, null));
    }

    @ExceptionHandler
    ResponseEntity<Api<Void>> business(BizException e) { return error(e.status, e.getMessage()); }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Api<Void>> field(MethodArgumentNotValidException e) {
        var field = e.getBindingResult().getFieldError();
        String key = field == null ? "" : field.getField();
        if (key.equals("accessVersion") || key.equals("requestId"))
            return error(400, "缺少有效的操作编号或授权版本，请先核对结果，再刷新页面重新办理");
        if (key.equals("sample"))
            return error(400, "请刷新菜单，核对最新菜品后重新选择");
        if (key.equals("expectedPending"))
            return error(400, "缺少核对状态，请刷新页面后重新处理");
        String label = switch (key) {
            case "name" -> "姓名";
            case "verified" -> "身份及授权核验";
            case "username" -> "登录账号";
            case "documentNo" -> "模拟证件号";
            case "contactName" -> "家属姓名";
            case "contactPhone", "phone" -> "家属电话";
            case "level" -> "护理级别";
            case "admittedOn" -> "入住日";
            case "bedId" -> "房号和床号";
            case "movedOutOn" -> "实际搬离日";
            case "nurseId" -> "护理员";
            case "age" -> "周岁";
            case "gender" -> "性别";
            default -> key.startsWith("differences") ? "差异事项、金额和移交状态" : "必填项和格式";
        };
        return error(400, "请核对" + label);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<Api<Void>> badInput() { return error(400, "提交的资料不完整或格式不正确，请核对"); }

    @ExceptionHandler({DuplicateKeyException.class, PessimisticLockingFailureException.class})
    ResponseEntity<Api<Void>> conflict() { return error(409, "资料已被占用或修改，请刷新后重试"); }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Api<Void>> storage(DataAccessException e) {
        LoggerFactory.getLogger(Errors.class).error("数据操作失败，异常类型为 {}", e.getClass().getSimpleName());
        return error(500, "资料暂时无法保存或读取，请稍后重试");
    }
}
