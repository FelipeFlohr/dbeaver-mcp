# Manual check: SSH agent on Windows

`SshAgentIT` runs only on Linux and macOS. This checklist covers the two Windows agents by hand:
the Windows OpenSSH agent (named pipe `\\.\pipe\openssh-ssh-agent`) and Pageant.

Expected result of every run: `execute_read_only_query` returns one row with `1` for `SELECT 1`.

## 1. Start a test SSH server and database

Run from the repository root in PowerShell:

```powershell
docker network create dbeaver-mcp-ssh-check
docker run -d --name dbeaver-mcp-check-db --network dbeaver-mcp-ssh-check --network-alias db -e POSTGRES_PASSWORD=check postgres:17
docker build -t dbeaver-mcp-test-sshd dbeaver-mcp/src/test/resources/ssh
docker run -d --name dbeaver-mcp-check-sshd --network dbeaver-mcp-ssh-check -p 127.0.0.1:2222:22 dbeaver-mcp-test-sshd
docker cp dbeaver-mcp-check-sshd:/keys/ed25519 $env:TEMP\dbeaver-mcp-check-ed25519
```

The SSH user is `tunnel`. The key has no passphrase.

## 2. Build the MCP server

```powershell
cd dbeaver-mcp
.\mvnw -B package -DskipTests
cd ..
```

Register it in an MCP client, for example Claude Code:

```powershell
claude mcp add dbeaver-mcp -- java -jar "$PWD\dbeaver-mcp\target\quarkus-app\quarkus-run.jar"
```

## 3. Create the DBeaver connection

In DBeaver, create a PostgreSQL connection named `ssh-agent-check`:

- Host `db`, port `5432`, database `postgres`, user `postgres`, password `check`, Save password on.
- SSH tab: Use SSH tunnel on, host `127.0.0.1`, port `2222`, user `tunnel`,
  authentication `Agent`, Save credentials on.

## 4. Windows OpenSSH agent

```powershell
Get-Service ssh-agent | Set-Service -StartupType Manual
Start-Service ssh-agent
ssh-add $env:TEMP\dbeaver-mcp-check-ed25519
```

If `ssh-add` complains about the file permissions, run
`icacls $env:TEMP\dbeaver-mcp-check-ed25519 /inheritance:r /grant:r "$($env:USERNAME):R"` first.

In the MCP client:

1. `list_available_connections`: `ssh-agent-check` shows `available: true`, `ssh: true`, `sshHops: 1`.
2. `execute_read_only_query` with `connectionName = ssh-agent-check` and `SELECT 1`: one row with `1`.

Then stop the agent and check the failure:

```powershell
Stop-Service ssh-agent
```

`list_available_connections` now shows `ssh-agent-check` with `unavailableReason: SSH_AGENT_NOT_FOUND`.

## 5. Pageant

1. Convert the key: `puttygen $env:TEMP\dbeaver-mcp-check-ed25519 -o $env:TEMP\dbeaver-mcp-check-ed25519.ppk`.
2. Keep the Windows OpenSSH agent stopped and make sure `SSH_AUTH_SOCK` is not set.
3. Start Pageant and add `dbeaver-mcp-check-ed25519.ppk`.
4. Restart the MCP client so the server starts again, then repeat the two calls from step 4. The same row comes back.
5. Close Pageant: the connection becomes `SSH_AGENT_NOT_FOUND`.

## 6. Clean up

```powershell
ssh-add -d $env:TEMP\dbeaver-mcp-check-ed25519
docker rm -f dbeaver-mcp-check-sshd dbeaver-mcp-check-db
docker network rm dbeaver-mcp-ssh-check
Remove-Item $env:TEMP\dbeaver-mcp-check-ed25519*
```

Delete the `ssh-agent-check` connection in DBeaver.
