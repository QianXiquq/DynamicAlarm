package local.dynamicalarm.sleeprule;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static local.dynamicalarm.sleeprule.SleepWakeRule.State.ASLEEP;
import static local.dynamicalarm.sleeprule.SleepWakeRule.State.AWAKE;

/** These scenarios also run from the standalone experiment script. */
public final class SleepWakeRuleTest {
    public static void main(String[] args) {
        countsOnlySleepingTime();
        latestTimeTakesPriority();
        alarmsWithoutSleepEvents();
        keepsTheFirstAsleepTime();
        handlesOutOfOrderEvents();
        keepsAReachedTargetWhenTheUserWakes();
        countsAcrossMidnight();
        ringsOnceWhenTheTwoTimesAreEqual();
        ignoresEventsOutsideTheArmedWindow();
        prefersAwakeWhenTimestampsConflict();
        rejectsInvalidConfiguration();
        System.out.println("11 sleep and wake scenarios passed.");
    }

    private static void countsOnlySleepingTime() {
        SleepWakeRule rule = armedForSevenHours("08:00");
        rule.record(ASLEEP, at("00:30"));
        expectWakeTime(rule, "07:30");
        rule.record(AWAKE, at("04:00"));
        expectWakeTime(rule, "08:00");
        rule.record(ASLEEP, at("04:10"));
        expectWakeTime(rule, "07:40");
        check(!rule.claimWake(at("07:40").minusMillis(1)), "do not claim before the target is due");
        check(rule.claimWake(at("07:40")), "claim exactly at the sleep target");
    }

    private static void latestTimeTakesPriority() {
        SleepWakeRule rule = armedForSevenHours("07:30");
        rule.record(ASLEEP, at("00:30"));
        rule.record(AWAKE, at("04:00"));
        rule.record(ASLEEP, at("04:10"));
        expectWakeTime(rule, "07:30");
        check(rule.claimWake(at("07:30")), "claim at the latest time");
        check(!rule.claimWake(at("07:40")), "a later target cannot trigger a second wake");
        check(rule.nextWakeTime().isEmpty(), "a claimed alarm has no pending wake time");
    }

    private static void alarmsWithoutSleepEvents() {
        SleepWakeRule rule = armedForSevenHours("08:00");
        expectWakeTime(rule, "08:00");
        check(!rule.claimWake(at("07:59")), "wait until the latest time without sleep data");
        check(rule.claimWake(at("08:00")), "sleep data is optional for the latest wake time");
    }

    private static void keepsTheFirstAsleepTime() {
        SleepWakeRule rule = armedForSevenHours("08:00");
        rule.record(ASLEEP, at("00:30"));
        rule.record(ASLEEP, at("00:30"));
        rule.record(AWAKE, at("04:00"));
        rule.record(AWAKE, at("04:05"));
        rule.record(ASLEEP, at("04:10"));
        rule.record(ASLEEP, at("04:12"));
        expectWakeTime(rule, "07:40");
    }

    private static void handlesOutOfOrderEvents() {
        SleepWakeRule rule = armedForSevenHours("08:00");
        rule.record(ASLEEP, at("04:10"));
        rule.record(ASLEEP, at("00:30"));
        rule.record(AWAKE, at("04:00"));
        expectWakeTime(rule, "07:40");
    }

    private static void keepsAReachedTargetWhenTheUserWakes() {
        SleepWakeRule rule = new SleepWakeRule(at("00:00"), Duration.ofHours(2), at("08:00"));
        rule.record(ASLEEP, at("01:00"));
        rule.record(AWAKE, at("04:00"));
        expectWakeTime(rule, "03:00");
        check(rule.claimWake(at("04:01")), "claim a target that became due before a late check");
    }

    private static void countsAcrossMidnight() {
        Instant previousEvening = at("23:00").minus(Duration.ofDays(1));
        SleepWakeRule rule = new SleepWakeRule(previousEvening, Duration.ofHours(7), at("08:00"));
        rule.record(ASLEEP, previousEvening.plus(Duration.ofMinutes(30)));
        expectWakeTime(rule, "06:30");
    }

    private static void ringsOnceWhenTheTwoTimesAreEqual() {
        SleepWakeRule rule = armedForSevenHours("07:30");
        rule.record(ASLEEP, at("00:30"));
        expectWakeTime(rule, "07:30");
        check(rule.claimWake(at("07:30")), "claim when both times are due");
        check(!rule.claimWake(at("07:30")), "claim only once at the same time");
    }

    private static void ignoresEventsOutsideTheArmedWindow() {
        SleepWakeRule rule = new SleepWakeRule(at("01:00"), Duration.ofHours(1), at("08:00"));
        rule.record(ASLEEP, at("00:30"));
        rule.record(ASLEEP, at("08:00"));
        expectWakeTime(rule, "08:00");
    }

    private static void prefersAwakeWhenTimestampsConflict() {
        SleepWakeRule rule = new SleepWakeRule(at("00:00"), Duration.ofHours(1), at("08:00"));
        rule.record(AWAKE, at("01:00"));
        rule.record(ASLEEP, at("01:00"));
        expectWakeTime(rule, "08:00");
        rule.record(ASLEEP, at("05:00"));
        expectWakeTime(rule, "06:00");
        rule.record(AWAKE, at("05:00"));
        expectWakeTime(rule, "08:00");
    }

    private static void rejectsInvalidConfiguration() {
        expectInvalid(() -> new SleepWakeRule(at("00:00"), Duration.ZERO, at("08:00")));
        expectInvalid(() -> new SleepWakeRule(at("08:00"), Duration.ofHours(7), at("08:00")));
    }

    private static SleepWakeRule armedForSevenHours(String latest) {
        return new SleepWakeRule(at("00:00"), Duration.ofHours(7), at(latest));
    }

    private static Instant at(String time) {
        return LocalDate.of(2026, 11, 27).atTime(LocalTime.parse(time)).toInstant(ZoneOffset.ofHours(8));
    }

    private static void expectWakeTime(SleepWakeRule rule, String time) {
        Optional<Instant> actual = rule.nextWakeTime();
        check(actual.equals(Optional.of(at(time))), "expected " + time + ", got " + actual);
    }

    private static void expectInvalid(Runnable createRule) {
        try {
            createRule.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("configuration should have been rejected");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) {
            throw new AssertionError(reason);
        }
    }
}
