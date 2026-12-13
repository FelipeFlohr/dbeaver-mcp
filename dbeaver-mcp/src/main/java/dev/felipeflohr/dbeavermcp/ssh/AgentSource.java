package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.AgentConnector;
import com.jcraft.jsch.AgentProxyException;

@FunctionalInterface
public interface AgentSource {

    AgentConnector open() throws AgentProxyException;
}
