package dev.felipeflohr.dbeavermcp.testsupport;

import dev.felipeflohr.dbeavermcp.time.Deadline;

import java.time.Duration;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class Waits {

    private static final Duration POLL_INTERVAL = Duration.ofMillis(50);

    private Waits() {
    }

    public static <T> T until(Supplier<T> value, Predicate<T> settled, Duration timeout) {
        Deadline deadline = Deadline.after(timeout);
        T current = value.get();
        while (!settled.test(current) && !deadline.passed()) {
            pause();
            current = value.get();
        }
        return current;
    }

    private static void pause() {
        try {
            Thread.sleep(POLL_INTERVAL);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
