package dev.felipeflohr.dbeavermcp;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MainTest {

    private static final String MAX_ROWS_KEY = "dbeavermcp.query.default-max-rows";

    @AfterEach
    void clearProperties() {
        System.clearProperty(MAX_ROWS_KEY);
    }

    @Test
    void dashDashArgumentsBecomeSystemProperties() {
        Main.applyArguments(new String[] {"--" + MAX_ROWS_KEY + "=10"});

        assertThat(System.getProperty(MAX_ROWS_KEY)).isEqualTo("10");
    }

    @Test
    void unknownArgumentsAreReturned() {
        List<String> unknown = Main.applyArguments(new String[] {"--verbose", "--other.key=1", "plain", "--" + MAX_ROWS_KEY + "=5"});

        assertThat(unknown).containsExactly("--verbose", "--other.key=1", "plain");
        assertThat(System.getProperty(MAX_ROWS_KEY)).isEqualTo("5");
    }
}
