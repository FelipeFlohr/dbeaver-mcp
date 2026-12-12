# Plano 5 — Distribuição: jlink, zips por sistema, teste de fumaça e release

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Entregar zips que rodam sem Java instalado (Windows x64, Linux x64, macOS ARM experimental), com a pasta `databases/`, encontrando tudo a partir da pasta de instalação, verificados por um teste de fumaça em cada sistema antes do release.

**Architecture:** O build Maven gera o fast-jar do Quarkus. Um job por sistema gera, com o `jlink` do JDK 25 daquele sistema, um runtime enxuto, monta a árvore `bin/ runtime/ app/ databases/` e empacota em zip. Os launchers definem `dbeavermcp.install-dir` pela própria localização. Um cliente MCP mínimo em Java de arquivo único (`tools/smoke/SmokeClient.java`) conversa com o launcher por STDIO contra um PostgreSQL instalado no runner.

**Tech Stack:** JDK 25 (Temurin) com `jlink`/`jdeps`, Quarkus 4.0.2 fast-jar, GitHub Actions (`ubuntu-latest`, `windows-latest`, `macos-latest` ARM), PostgreSQL nativo de cada runner.

**Spec:** `docs/superpowers/specs/2026-12-12-rework-design.md` (seções 9 e 15, item 1).

**Repositório:** `dbeaver-mcp`. **Branch:** `rework/distribution`, a partir de `origin/master` depois do merge do Plano 3 (pode correr em paralelo ao Plano 4).

## Global Constraints

- Árvore do zip, nesta forma exata:
  ```
  dbeaver-mcp/
    bin/dbeaver-mcp        (sh, chmod +x)
    bin/dbeaver-mcp.cmd
    runtime/               (jlink)
    app/                   (conteúdo de target/quarkus-app)
    databases/README.md    (como adicionar um banco; aponta para o guia do Plano 6)
    LICENSE
    README.md
  ```
- Nomes dos zips: `dbeaver-mcp-<versão>-windows-x64.zip`, `dbeaver-mcp-<versão>-linux-x64.zip`, `dbeaver-mcp-<versão>-macos-arm64.zip`.
- Launchers: nunca dependem do diretório de trabalho; não exigem Java instalado; repassam todos os argumentos; não escrevem nada em stdout antes da JVM.
- macOS: experimental; o README (Plano 6) traz `xattr -dr com.apple.quarantine <pasta>`.
- Os antigos `scripts/run.sh`/`run.bat` (download de JRE) já saíram no Plano 3.

## Review Focus

1. **Pasta de instalação com espaço ou acento (`C:\Program Files\DBeaver MCP`, `/Users/joão/mcp`).** O esperado: o launcher funciona e `databases/` é achada. Teste de fumaça na Tarefa 3 roda a partir de uma pasta com espaço e acento.
2. **Launcher chamado por link simbólico (Linux/macOS) ou de outro diretório de trabalho.** O esperado: `install-dir` é a pasta real do zip. Teste na Tarefa 2.
3. **Driver da comunidade que precisa de módulo do JDK ausente no runtime (ex.: `java.security.jgss` para Kerberos, `java.desktop` por `java.beans`).** O esperado: o runtime inclui o conjunto de módulos definido na Tarefa 1, e um driver da comunidade real roda no teste de fumaça. Teste na Tarefa 3.
4. **O cliente de IA inicia o MCP com um `PATH`/ambiente mínimo.** O esperado: o launcher não depende de nada do `PATH`. Teste na Tarefa 3 (`env -i` no Linux/macOS; ambiente reduzido no Windows).
5. **Zip do macOS em quarentena.** O esperado: documentado; não testável no CI. Coberto no Plano 6.

---

### Task 1: POC do jlink — conjunto de módulos

**Files:**
- Create: `distribution/modules.txt` (lista de módulos, um por linha, com comentário do motivo)
- Create: `distribution/jlink.sh`, `distribution/jlink.ps1` (`jlink --add-modules $(modules) --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output <dir>`)
- Modify: `docs/superpowers/specs/2026-12-12-rework-design.md` seção 15, item 1 (resultado da POC)

- [ ] **Step 1: Levantar os módulos usados pela aplicação**

Run: `jdeps --ignore-missing-deps --multi-release 25 --print-module-deps --recursive --class-path 'dbeaver-mcp/target/quarkus-app/lib/main/*' dbeaver-mcp/target/quarkus-app/quarkus-run.jar`

- [ ] **Step 2: Montar `modules.txt`** = saída do Step 1 ∪ módulos que drivers JDBC e o Groovy costumam usar fora do que o `jdeps` vê por reflexão: `java.sql`, `java.naming`, `java.management`, `java.security.jgss`, `java.security.sasl`, `java.desktop`, `java.scripting`, `java.xml`, `java.net.http`, `jdk.crypto.ec`, `jdk.crypto.cryptoki`, `jdk.charsets`, `jdk.localedata`, `jdk.zipfs`, `jdk.unsupported`, `jdk.net`, `jdk.naming.dns`, `jdk.security.auth`. Cada linha com o porquê.
- [ ] **Step 3: Gerar o runtime e rodar a aplicação com ele**

Run: `distribution/jlink.sh target/runtime && target/runtime/bin/java -Ddbeavermcp.install-dir=. -jar dbeaver-mcp/target/quarkus-app/quarkus-run.jar < /dev/null`
Expected: a aplicação sobe e encerra ao fechar o stdin, sem `NoClassDefFoundError` nem `ClassNotFoundException` no stderr.

- [ ] **Step 4: Registrar tamanho do runtime e lista final** na seção 15 do desenho.
- [ ] **Step 5: Commit** — `git commit -am "build: define the jlink module set for the bundled runtime"`

---

### Task 2: Launchers e montagem do zip

**Files:**
- Create: `distribution/bin/dbeaver-mcp` (sh POSIX)
- Create: `distribution/bin/dbeaver-mcp.cmd`
- Create: `distribution/databases/README.md`
- Create: `distribution/package.sh`, `distribution/package.ps1` (monta a árvore em `target/dist/dbeaver-mcp/` e gera o zip com o nome da seção Global Constraints; argumentos: versão, sistema, arquitetura)
- Create: `distribution/test/launcher-test.sh` (Linux/macOS), `distribution/test/launcher-test.ps1` (Windows)

**Interfaces:**
- `bin/dbeaver-mcp`: resolve a própria pasta seguindo links (`readlink -f` quando existir; laço `readlink` no macOS, que não tem `-f` em versões antigas), `INSTALL_DIR="$(dirname "$BIN_DIR")"`, `exec "$INSTALL_DIR/runtime/bin/java" -Ddbeavermcp.install-dir="$INSTALL_DIR" $DBEAVER_MCP_JAVA_OPTS -jar "$INSTALL_DIR/app/quarkus-run.jar" "$@"`.
- `bin/dbeaver-mcp.cmd`: `@echo off`, `setlocal`, `set "INSTALL_DIR=%~dp0.."`, `"%INSTALL_DIR%\runtime\bin\java.exe" "-Ddbeavermcp.install-dir=%INSTALL_DIR%" %DBEAVER_MCP_JAVA_OPTS% -jar "%INSTALL_DIR%\app\quarkus-run.jar" %*`.
- `DBEAVER_MCP_JAVA_OPTS`: variável opcional para opções de JVM (ex.: `-Xmx`).

- [ ] **Step 1: Escrever os testes de launcher que falham** (`launcher-test.*`, com um `quarkus-run.jar` falso que imprime em stderr `install-dir` e os argumentos):
  - `install-dir` correto chamando de outro diretório de trabalho.
  - `install-dir` correto via link simbólico (Linux/macOS).
  - argumentos com espaço passam intactos (`--dbeavermcp.dbeaver.workspace-dir=/tmp/a b`).
  - pasta de instalação com espaço e acento.
  - stdout vazio (o launcher não imprime nada).
- [ ] **Step 2: Rodar e ver falhar.** **Step 3: Implementar** launchers e `package.*`. **Step 4: Rodar e ver passar** (localmente no Windows com `launcher-test.ps1`; Linux pelo Git Bash não vale — o Linux roda no CI da Tarefa 4).
- [ ] **Step 5: Commit** — `git commit -am "build: add install-dir aware launchers and zip packaging"`

---

### Task 3: Teste de fumaça por STDIO

**Files:**
- Create: `tools/smoke/SmokeClient.java` (Java de arquivo único, rodado com `java SmokeClient.java`; só JDK, sem dependências)
- Create: `tools/smoke/README.md`

**Interfaces:**
- `java tools/smoke/SmokeClient.java --install <pasta-do-zip-extraído> --pg-host localhost --pg-port 5432 --pg-user <u> --pg-password <p> --pg-database <db> [--community-jar <caminho-mysql-ou-outro.jar>]`
- O cliente:
  1. cria um workspace falso do DBeaver numa pasta temporária (`General/.dbeaver/data-sources.json` + `credentials-config.json` cifrado — mesma cifra do `DbeaverWorkspaceFixture` do Plano 3) com uma conexão PostgreSQL;
  2. se `--community-jar` vier, cria `databases/<provider>/` na pasta instalada com o jar e um `dialect.groovy` mínimo, e uma segunda conexão que usa esse driver (o teste usa o próprio PostgreSQL com o driver `generic`-style de outro jar — ver Step 2);
  3. inicia `bin/dbeaver-mcp` (ou `.cmd`) com `--dbeavermcp.dbeaver.workspace-dir=<temp>` e ambiente mínimo (Review Focus 4);
  4. manda `initialize`, `notifications/initialized`, `tools/list`, `tools/call list_available_connections`, `tools/call execute_read_only_query` com `["SELECT 1 AS one", "DELETE FROM pg_class"]`;
  5. verifica: duas tools; conexão disponível; primeiro resultado com `one = 1`; segundo com `error.kind = REJECTED`; stdout só com JSON-RPC válido; processo encerra ao fechar o stdin em até 10 s;
  6. sai com código 0 ou 1 e imprime o motivo.

- [ ] **Step 1: Escrever o `SmokeClient`.**
- [ ] **Step 2: Caminho da comunidade no fumaça.** Usar o driver PostgreSQL baixado do Maven Central numa versão diferente da embutida, colocado em `databases/postgresql/postgres-jdbc/` (prova o override e o classloader do driver dentro do runtime jlink, Review Focus 3) e, numa segunda conexão com provider `generic` e driver `pg-community`, uma pasta `databases/generic/pg-community/` com o mesmo jar e um `dialect.groovy` mínimo.
- [ ] **Step 3: Rodar localmente no Windows** contra um PostgreSQL local (contêiner `postgres:latest` publicado na 5432) a partir de uma pasta `C:\Temp\dbeaver mcp ção\` (Review Focus 1).
Expected: `SMOKE OK`.
- [ ] **Step 4: Commit** — `git commit -am "test: add an STDIO smoke test for the packaged distribution"`

---

### Task 4: Workflows de CI e de release

**Files:**
- Modify: `.github/workflows/test.yml` — novo job `package` em matriz (`ubuntu-latest`/linux-x64, `windows-latest`/windows-x64, `macos-latest`/macos-arm64), depende do job de testes; cada um: `setup-java` Temurin 25, `./mvnw -B package -DskipTests`, `distribution/jlink.*`, `distribution/package.*`, `launcher-test.*`, instala PostgreSQL nativo do runner (ação multiplataforma de setup de Postgres — escolher uma mantida e que suporte os três sistemas; sem Docker no macOS), extrai o zip numa pasta com espaço e acento e roda o `SmokeClient`.
- Replace: `.github/workflows/release.yml` — em tag `v*`: mesma matriz gera e testa os zips; um job final cria a release com `gh release create <tag> <zips> --generate-notes`, marcando como pre-release quando a tag tiver `-` (ex.: `v2.0.0-rc.1`). Permissões mínimas: `contents: write` só no job de release; `packages: read` para baixar `dbpeek`/`dbeaver-config`.

- [ ] **Step 1: Escrever os workflows.**
- [ ] **Step 2: Validar a sintaxe** — `actionlint` se disponível (`go run github.com/rhysd/actionlint/cmd/actionlint@latest`), senão revisão manual.
- [ ] **Step 3: Push da branch e conferir o job `package` verde nos três sistemas** — `git push -u origin rework/distribution`; abrir o PR e acompanhar o CI.
- [ ] **Step 4: Se o macOS falhar por algo específico do sistema**, registrar no desenho e marcar o job do macOS com `continue-on-error: true` (experimental), avisando o Felipe; Windows e Linux têm de passar.
- [ ] **Step 5: Commit** — `git commit -am "ci: package, smoke-test and release per-OS distributions"`

O primeiro release (`v2.0.0`) é decisão do Felipe, depois do merge dos Planos 3 a 6.
