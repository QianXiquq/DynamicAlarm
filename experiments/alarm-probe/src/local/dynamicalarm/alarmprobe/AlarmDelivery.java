package local.dynamicalarm.alarmprobe;

final class AlarmDelivery {
    private AlarmDelivery() {}

    static boolean shouldRing(long scheduledAt, long requestedAt, long deliveredAt) {
        return matches(scheduledAt, requestedAt) && deliveredAt >= scheduledAt;
    }

    static boolean matches(long activeAt, long requestedAt) {
        return activeAt > 0 && activeAt == requestedAt;
    }
}
