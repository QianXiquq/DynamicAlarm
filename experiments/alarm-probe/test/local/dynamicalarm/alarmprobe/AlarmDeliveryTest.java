package local.dynamicalarm.alarmprobe;

public final class AlarmDeliveryTest {
    public static void main(String[] args) {
        check(AlarmDelivery.shouldRing(2_000, 2_000, 2_000), "ring on time");
        check(AlarmDelivery.shouldRing(2_000, 2_000, 2_010), "allow late delivery");
        check(!AlarmDelivery.shouldRing(2_000, 2_000, 1_999), "reject early delivery");
        check(!AlarmDelivery.shouldRing(3_000, 2_000, 3_000), "reject replaced alarm");
        check(!AlarmDelivery.shouldRing(0, 2_000, 2_000), "reject cancelled or already used alarm");
        check(!AlarmDelivery.shouldRing(0, 0, 2_000), "reject missing alarm");
        check(AlarmDelivery.matches(2_000, 2_000), "show the currently ringing alarm");
        check(!AlarmDelivery.matches(0, 2_000), "ignore a screen launch after stopping");
        check(!AlarmDelivery.matches(3_000, 2_000), "ignore a stop action for a previous alarm");
        System.out.println("Alarm delivery tests passed.");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) {
            throw new AssertionError(reason);
        }
    }
}
