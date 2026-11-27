package local.dynamicalarm.sleeprule;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

/** One armed alarm. Sleep event timestamps come from the notifications' system publication times. */
public final class SleepWakeRule {
    public enum State {
        ASLEEP,
        AWAKE
    }

    private final Instant armedAt;
    private final Duration targetSleep;
    private final Instant latestWakeTime;
    private final SortedMap<Instant, State> events = new TreeMap<>();
    private boolean wakeClaimed;

    public SleepWakeRule(Instant armedAt, Duration targetSleep, Instant latestWakeTime) {
        this.armedAt = Objects.requireNonNull(armedAt);
        this.targetSleep = Objects.requireNonNull(targetSleep);
        this.latestWakeTime = Objects.requireNonNull(latestWakeTime);
        if (targetSleep.isZero() || targetSleep.isNegative() || !latestWakeTime.isAfter(armedAt)) {
            throw new IllegalArgumentException("Sleep duration and the armed time window must be positive");
        }
    }

    public synchronized void record(State state, Instant publishedAt) {
        Objects.requireNonNull(state);
        Objects.requireNonNull(publishedAt);
        if (wakeClaimed || publishedAt.isBefore(armedAt) || !publishedAt.isBefore(latestWakeTime)) {
            return;
        }
        // If conflicting states share a timestamp, pause counting at that instant.
        events.merge(publishedAt, state, (previous, next) -> previous == State.AWAKE ? previous : next);
    }

    public synchronized Optional<Instant> nextWakeTime() {
        if (wakeClaimed) {
            return Optional.empty();
        }

        Duration remaining = targetSleep;
        Instant asleepSince = null;
        for (Map.Entry<Instant, State> event : events.entrySet()) {
            if (event.getValue() == State.ASLEEP) {
                if (asleepSince == null) {
                    asleepSince = event.getKey();
                }
                continue;
            }
            if (asleepSince == null) {
                continue;
            }
            Duration slept = Duration.between(asleepSince, event.getKey());
            if (slept.compareTo(remaining) >= 0) {
                return Optional.of(asleepSince.plus(remaining));
            }
            remaining = remaining.minus(slept);
            asleepSince = null;
        }
        if (asleepSince != null && Duration.between(asleepSince, latestWakeTime).compareTo(remaining) >= 0) {
            return Optional.of(asleepSince.plus(remaining));
        }
        return Optional.of(latestWakeTime);
    }

    /** Atomically returns true to exactly one caller when this alarm is due. */
    public synchronized boolean claimWake(Instant checkedAt) {
        Objects.requireNonNull(checkedAt);
        Optional<Instant> nextWake = nextWakeTime();
        if (nextWake.isEmpty() || checkedAt.isBefore(nextWake.get())) {
            return false;
        }
        wakeClaimed = true;
        return true;
    }
}
