package dev.felipeflohr.dbeavermcp.ssh;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JnaVersionsTest {

    @Test
    void jnaCoreMatchesTheJnaPlatformThatTheWindowsAgentsUse() {
        String platformVersion = Kernel32.class.getPackage().getImplementationVersion().split(" ")[0];

        assertThat(Native.VERSION).isEqualTo(platformVersion);
    }
}
