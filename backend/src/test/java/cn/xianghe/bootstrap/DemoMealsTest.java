package cn.xianghe.bootstrap;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class DemoMealsTest {
    private String url(String db) {
        return "jdbc:mysql://127.0.0.1:3306/" + db
                + "?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8";
    }

    @Test void noSampleWritesOutsideSeededLocalDemo() {
        var jdbc=mock(JdbcTemplate.class);
        for (var db:List.of("xianghe_test","xianghe_trial_v050","other")) {
            var job=new DemoMeals(jdbc,"sample",url(db));
            job.run(null);
            job.replenish();
        }
        new DemoMeals(jdbc,"",url("xianghe_v05")).run(null);
        verifyNoInteractions(jdbc);
        var absent=new DemoMeals(jdbc,"sample",url("xianghe_v05"));
        absent.run(null);
        absent.replenish();
        verify(jdbc).queryForObject(contains("v03-demo"),eq(Boolean.class));
        verifyNoMoreInteractions(jdbc);
    }

    @Test void sevenDaysAndMidnightBufferRollAcrossYearWithoutWritingFullWindow() {
        var jdbc=mock(JdbcTemplate.class);
        var start=LocalDate.of(2026,12,31);
        when(jdbc.queryForObject(contains("v03-demo"),eq(Boolean.class))).thenReturn(true);
        when(jdbc.queryForObject(anyString(),eq(LocalDate.class))).thenReturn(start,start,start.plusDays(1));
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(LocalDate.class),any(LocalDate.class)))
                .thenReturn(0,24,21);
        var job=new DemoMeals(jdbc,"sample",url("xianghe_v05"));
        job.run(null);
        job.replenish();
        job.replenish();
        for (int day=0;day<=8;day++) {
            for (var slot:List.of("BREAKFAST","LUNCH","DINNER")) {
                verify(jdbc,times(day==0 || day==8 ? 1 : 2))
                    .update(contains("ON DUPLICATE KEY UPDATE id=id"),eq(start.plusDays(day)),eq(slot),
                        matches(".+"),matches(".+"));
            }
        }
    }
}
