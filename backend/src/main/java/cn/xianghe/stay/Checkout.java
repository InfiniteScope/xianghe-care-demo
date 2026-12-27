package cn.xianghe.stay;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static cn.xianghe.common.BizException.invalid;

public record Checkout(@NotNull LocalDate movedOutOn, @NotNull Boolean movedOut, @NotNull Boolean handedOver,
                       @NotNull Boolean checked, @NotNull Boolean hasDifferences,
                       @NotNull @Size(max=50) List<@NotNull @Valid Difference> differences) {
    public record Difference(@NotBlank @Size(max=80) String item,
                             @NotNull @Digits(integer=8, fraction=2) BigDecimal amount,
                             @NotNull Boolean transferred) {}

    void verify(LocalDate admitted, LocalDate today) {
        if (!movedOut) throw invalid("长者尚未实际搬离，不能腾床");
        if (movedOutOn.isBefore(admitted) || movedOutOn.isAfter(today)) throw invalid("实际搬离日须在入住日至今天之间");
        if (!handedOver) throw invalid("请先完成离院交接");
        if (!checked) throw invalid("请先核对账目");
        if (hasDifferences != !differences.isEmpty()) throw invalid("请核对差异选项和逐笔明细");
        for (int i=0; i<differences.size(); i++) {
            var row = differences.get(i);
            if (row.amount().signum()==0) throw invalid("第 " + (i+1) + " 笔差额不能为零");
            if (!row.transferred()) throw invalid("第 " + (i+1) + " 笔差异尚未移交财务");
        }
    }
}
