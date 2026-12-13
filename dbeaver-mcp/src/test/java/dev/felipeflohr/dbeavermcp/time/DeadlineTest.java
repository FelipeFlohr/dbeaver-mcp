package dev.felipeflohr.dbeavermcp.time;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class DeadlineTest {

    @Test
    void freshDeadlineHasAtMostItsLimitLeft() {
        Deadline deadline = Deadline.after(Duration.ofSeconds(30));

        assertThat(deadline.remaining()).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(30));
        assertThat(deadline.passed()).isFalse();
    }

    @Test
    void passedDeadlineHasNothingLeftAndNeverGoesNegative() {
        Deadline deadline = Deadline.after(Duration.ZERO);

        assertThat(deadline.remaining()).isZero();
        assertThat(deadline.passed()).isTrue();
    }

    @Test
    void atMostNeverGivesMoreThanWhatIsLeft() {
        Deadline deadline = Deadline.after(Duration.ofSeconds(2));

        assertThat(deadline.atMost(Duration.ofSeconds(15))).isLessThanOrEqualTo(Duration.ofSeconds(2));
        assertThat(deadline.atMost(Duration.ofMillis(500))).isEqualTo(Duration.ofMillis(500));
    }

    @Test
    void limitMessageNamesTheLimitAndWhatItCameBefore() {
        assertThat(Deadline.after(Duration.ofSeconds(30)).limitReachedBefore("connecting"))
                .isEqualTo("the call reached its 30-second time limit before connecting");
    }
}
