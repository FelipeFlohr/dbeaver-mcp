package dev.felipeflohr.dbeavermcp.time;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class DeadlineTest {

    @Test
    void freshDeadlineHasItsWholeLimitLeft() {
        Deadline deadline = Deadline.after(Duration.ofSeconds(30));

        assertThat(deadline.limit()).isEqualTo(Duration.ofSeconds(30));
        assertThat(deadline.remaining()).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(30));
        assertThat(deadline.passed()).isFalse();
    }

    @Test
    void passedDeadlineHasNothingLeftAndNeverGoesNegative() throws InterruptedException {
        Deadline deadline = Deadline.after(Duration.ofMillis(1));

        Thread.sleep(20);

        assertThat(deadline.remaining()).isZero();
        assertThat(deadline.passed()).isTrue();
    }

    @Test
    void atMostNeverGivesMoreThanWhatIsLeft() {
        Deadline deadline = Deadline.after(Duration.ofSeconds(2));

        assertThat(deadline.atMost(Duration.ofSeconds(15))).isLessThanOrEqualTo(Duration.ofSeconds(2));
        assertThat(deadline.atMost(Duration.ofMillis(500))).isEqualTo(Duration.ofMillis(500));
    }
}
