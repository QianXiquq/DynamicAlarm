package local.dynamicalarm.notificationprobe;

enum SleepEvent {
    ASLEEP("监测到入睡"),
    AWAKE("监测到醒来");

    final String message;

    SleepEvent(String message) {
        this.message = message;
    }

    static boolean isMiHome(String packageName) {
        return "com.xiaomi.smarthome".equals(packageName);
    }

    static SleepEvent match(CharSequence... fields) {
        boolean asleep = false;
        boolean awake = false;
        for (CharSequence field : fields) {
            if (field == null) {
                continue;
            }
            asleep |= ASLEEP.message.contentEquals(field);
            awake |= AWAKE.message.contentEquals(field);
        }
        if (asleep == awake) {
            return null;
        }
        return asleep ? ASLEEP : AWAKE;
    }
}
