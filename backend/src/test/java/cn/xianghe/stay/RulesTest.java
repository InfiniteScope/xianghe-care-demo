package cn.xianghe.stay;

import cn.xianghe.common.BizException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RulesTest {
    private final LocalDate today=LocalDate.of(2026,12,27);
    private Checkout checkout(LocalDate day, boolean moved, boolean handover, boolean checked, boolean flag,
                              Checkout.Difference... rows) {
        return new Checkout(day,moved,handover,checked,flag,List.of(rows));
    }
    private void rejected(Checkout input) {
        assertEquals(400,assertThrows(BizException.class,()->input.verify(today.minusDays(3),today)).status);
    }

    @Test void checkoutRequiresActualMoveHandoverAndChecking() {
        rejected(checkout(today,false,true,true,false));
        rejected(checkout(today,true,false,true,false));
        rejected(checkout(today,true,true,false,false));
        checkout(today,true,true,true,false).verify(today,today);
    }

    @Test void allowLateCheckoutButNoImpossibleDates() {
        rejected(checkout(today.plusDays(1),true,true,true,false));
        rejected(checkout(today.minusDays(4),true,true,true,false));
        checkout(today.minusDays(1),true,true,true,false).verify(today.minusDays(2),today);
    }

    @Test void reconcileEveryDifferenceIncludingCredits() {
        var credit=new Checkout.Difference("床费",new BigDecimal("-20.00"),true);
        rejected(checkout(today,true,true,true,true));
        rejected(checkout(today,true,true,true,false,credit));
        rejected(checkout(today,true,true,true,true,credit,new Checkout.Difference("护理",BigDecimal.ONE,false)));
        rejected(checkout(today,true,true,true,true,new Checkout.Difference("护理",BigDecimal.ZERO,true)));
        checkout(today,true,true,true,true,credit).verify(today,today);
    }
}
