package dev.felipeflohr.dbeavermcp.testsupport;

import com.jcraft.jsch.AgentConnector;
import com.jcraft.jsch.Buffer;
import dev.felipeflohr.dbeavermcp.ssh.AgentCandidate;
import dev.felipeflohr.dbeavermcp.ssh.SshAgents;

import java.util.List;

public final class FakeAgents {

    private FakeAgents() {
    }

    public static SshAgents none() {
        return new SshAgents(List.of());
    }

    public static SshAgents running() {
        return new SshAgents(List.of(new AgentCandidate("fake agent", () -> connector("fake agent", true))));
    }

    public static AgentConnector connector(String name, boolean available) {
        return new AgentConnector() {

            @Override
            public String getName() {
                return name;
            }

            @Override
            public boolean isAvailable() {
                return available;
            }

            @Override
            public void query(Buffer buffer) {
                throw new UnsupportedOperationException("fake agent " + name);
            }
        };
    }
}
