package cn.xianghe.stay;

import java.time.*;

public record Stay(long id, long personId, String name, int age, String gender, String level, long bedId,
                   String bed, long nurseId, String nurse, LocalDateTime admittedAt, LocalDateTime dischargedAt,
                   String admittedBy, String dischargedBy, String familyName, boolean shared, int todayCount,
                   LocalDate movedOutOn, String documentNo, String contactName, String contactPhone,
                   String elderAccountStatus) {}
