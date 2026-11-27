package local.dynamicalarm.notificationprobe;

public final class SleepEventTest {
    public static void main(String[] args) {
        check(SleepEvent.isMiHome("com.xiaomi.smarthome"), "accept official Mi Home package");
        check(!SleepEvent.isMiHome("com.xiaomi.smarthome.fake"), "reject similar package name");
        check(!SleepEvent.isMiHome(null), "reject missing package name");
        check(SleepEvent.match("米家", "监测到入睡", null) == SleepEvent.ASLEEP, "match asleep body");
        check(SleepEvent.match(new StringBuilder("监测到醒来"), null) == SleepEvent.AWAKE, "match awake title");
        check(SleepEvent.match("米家", null, "监测到醒来") == SleepEvent.AWAKE, "match expanded body");
        check(SleepEvent.match("监测到入睡", "监测到入睡") == SleepEvent.ASLEEP, "allow repeated matching fields");
        check(SleepEvent.match("监测到入睡", "监测到醒来") == null, "reject conflicting fields");
        check(SleepEvent.match("监测到入睡预警", "米家") == null, "reject partial match");
        check(SleepEvent.match(null, null) == null, "reject missing text");
        System.out.println("Sleep notification classification tests passed.");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) {
            throw new AssertionError(reason);
        }
    }
}
