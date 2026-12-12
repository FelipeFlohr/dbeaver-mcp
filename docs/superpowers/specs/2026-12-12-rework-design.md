# Rework do DBeaver MCP — desenho

Data: 2026-12-12. Estado: aprovado em 2026-12-12 (seção 12 ampliada a pedido do Felipe na aprovação).

Marcações neste documento:
- **(decidido)**: decidido pelo Felipe durante a conversa de desenho.
- **(escolha do desenho)**: proposto durante o desenho e não contestado, ou decidido aqui para fechar o documento. Pode ser revisto.
- **(a verificar)**: depende de uma checagem técnica antes ou durante a implementação.

## 1. Intenção

O DBeaver MCP é um servidor MCP que deixa assistentes de IA (Claude Code, Gemini CLI, Claude Desktop...) consultarem, em modo somente leitura, os bancos de dados já configurados no DBeaver do usuário. Ele lê as conexões e as credenciais do DBeaver; o usuário não configura nada além disso.

A versão atual (Spring Boot 4 + Spring AI 2.0 milestone, Gradle, Java 25) está escrita "de uma maneira antiga": cada banco é uma implementação dentro do núcleo, adicionar um banco exige um PR aprovado pelo mantenedor, e o projeto acumulou recursos que fogem do foco (parser de entidades JPA, servidor HTTP com várias instâncias).

O rework tem três motivos:

1. **Modularizar os bancos.** Postgres, Oracle e Firebird continuam oficiais. Qualquer outro banco pode ser adicionado pela comunidade, na própria máquina, com um script, sem depender de aprovação do mantenedor. Há PRs abertos pedindo bancos novos (MySQL); o objetivo é que esse tipo de contribuição não precise passar pelo núcleo.
2. **Simplificar.** Duas tools, STDIO, nada além disso.
3. **Apoiar-se nas bibliotecas já extraídas.** `dbpeek` (execução read-only com guardas) e `dbeaver-config` (leitura de conexões, credenciais e drivers do DBeaver) já existem e são testadas. O MCP vira uma casca fina sobre elas.

## 2. Objetivos, não-objetivos e anti-objetivos

**Objetivos**
- Consultas somente leitura em qualquer conexão do DBeaver para a qual exista dialeto (oficial ou de script).
- Vários comandos SQL numa única chamada, para evitar idas e voltas com a IA.
- Adicionar um banco novo = colocar um script Groovy numa pasta. Sem compilar, sem PR.
- SSH completo: senha, chave privada (com ou sem passphrase), agente SSH e jump servers.
- Distribuição em zip autossuficiente (Java incluído) para Windows, Linux e macOS.

**Não-objetivos (fora deste rework)**
- Servidor HTTP / várias instâncias (removido).
- Parser de entidades JPA (removido).
- Tools de metadados (navegar schemas/tabelas sem SQL). O agente descobre a estrutura com SQL.
- Skill para agentes. Só o MCP.
- CLI.
- Imagem nativa (GraalVM).
- Salvar resultados grandes em arquivo: fica a cargo do cliente MCP (o Claude Code já faz isso acima de 25 mil tokens / 50 mil caracteres).
- Verificar se o usuário do banco tem permissão de escrita **(decidido: não fazer, nem na listagem nem na consulta)**.
- Lista de palavras ou frases proibidas (`DROP SCHEMA`, etc.) **(decidido: não fazer; ver seção 7)**.
- PRs abertos da comunidade (#18 e #20): ignorados. O rework não parte deles.

**Anti-objetivos (o que faria o rework falhar mesmo funcionando)**
- Uma conexão executar algo que modifique dados por causa de um banco "genérico" cujo modo read-only o MCP assumiu que funcionava. Por isso não há fallback automático para dialeto genérico (seção 5.3).
- `list_connections` abrir conexão com banco. Com 100 conexões configuradas, listar não pode abrir 100 conexões.
- Um script ou driver com problema derrubar o servidor inteiro.
- Carregar scripts a partir do diretório de trabalho (PWD) do processo, que é o projeto aberto no cliente de IA (seção 9.1).

## 3. Restrições

- Java. Quarkus em modo JVM **(decidido)**. Sem imagem nativa.
- Transporte STDIO apenas. Nada pode ser escrito em stdout além do protocolo MCP; logs vão para stderr (a extensão `quarkus-mcp-server-stdio` já redireciona o log de console para stderr).
- Bibliotecas: `dbpeek` (Java 17+, Maven, publicada no GitHub Packages) e `dbeaver-config` (Maven, GitHub Packages). O GitHub Packages exige token do GitHub até para baixar pacotes públicos: CI e contribuidores do núcleo precisam configurar um. Quem só escreve script Groovy não compila nada.
- O mantenedor não tem Mac: o suporte a macOS é validado só por CI e marcado como experimental.

## 4. Abordagens consideradas

**A. Três repositórios, MCP fino (escolhida pelo Felipe).** `dbpeek` recebe as mudanças necessárias (seção 10) e um release novo; `dbeaver-config` recebe ajustes se necessário; `dbeaver-mcp` é reescrito do zero em Quarkus no mesmo repositório e concentra o que é dele: scripts Groovy, resolução de drivers, SSH e as tools. Mantém a separação recém-feita e as bibliotecas reutilizáveis. Custo: mudanças transversais viram releases em mais de um repositório, e o token do GitHub Packages para compilar.

**B. Monorepo.** As três coisas como módulos de um build só. Commit atômico e sem token, mas desfaz a extração recente, exige migrar histórico, CI e rulesets, e unificar Maven/Gradle.

**C. A + publicação no Maven Central.** Resolve o token sem juntar repositórios, mas exige conta Sonatype, GPG e verificação do namespace `dev.felipeflohr`. Infraestrutura sem relação com o rework; pode vir depois de A sem mudar código.

Também foram descartados, em discussões anteriores:
- **Outra linguagem / ODBC / "driver universal".** JDBC já é o driver universal; o DBeaver é Java e as conexões dele são URLs JDBC; as bibliotecas já estão em Java.
- **Descritor declarativo (YAML) para bancos da comunidade.** Não cobre conversão de tipos exóticos, que é requisito.
- **Plugin JAR via `ServiceLoader`.** Exige build do autor; o Groovy entrega o mesmo poder com um arquivo só.
- **Skill / CLI em vez de MCP.** As críticas ao MCP são sobre custo de contexto de servidores com dezenas de tools; aqui são duas. Um processo que fica de pé reaproveita túnel SSH e conexões, e o MCP funciona em mais clientes.

## 5. Bancos de dados

### 5.1 Oficiais e comunidade

- **Oficiais:** PostgreSQL, Oracle e Firebird **(decidido)**. Dialeto em Java compilado (módulos `dbpeek-postgres`, `dbpeek-oracle`, `dbpeek-firebird`) e driver JDBC embutido na distribuição.
- **Comunidade:** qualquer outro banco configurado no DBeaver, desde que exista um script Groovy que o reivindique.

### 5.2 A pasta de cada banco

Cada conexão no `data-sources.json` do DBeaver tem `provider` e `driver` (ex.: `postgresql` / `postgres-jdbc`, `oracle` / `oracle_thin`, `mysql` / `mysql8`). O id do driver **não é único sozinho**: no DBeaver 26.3 o provider `generic` tem drivers chamados `postgresql` e `oracle`, e também abriga Firebird (`firebird_jaybird`, `firebird_jaybird3`), SQLite, DB2, SQL Server e outros. Por isso a chave é o par provider + driver.

Tudo o que o usuário acrescenta para um banco fica numa pasta só, dentro de `databases/` na instalação do MCP **(decidido: pasta única com script e drivers)**:

```
databases/
├── mysql/                     ← vale para todos os drivers do provider mysql
│   ├── dialect.groovy
│   └── mysql-connector-j.jar
├── mysql/mariaDB/             ← mais específico: só o driver mariaDB do provider mysql
│   └── dialect.groovy
├── generic/sqlite_jdbc/       ← provider generic sempre exige a subpasta do driver
│   └── dialect.groovy
└── oracle/                    ← só override do driver oficial, sem script
    └── ojdbc11.jar
```

- Para uma conexão `<provider>`/`<driver>`, o MCP procura primeiro `databases/<provider>/<driver>/` e depois `databases/<provider>/` **(escolha do desenho)**. A pasta mais específica vence por inteiro (script e JARs), sem mistura entre as duas.
- O provider `generic` não aceita pasta de nível de provider: ele junta bancos sem relação entre si, e um script nele pegaria todos.
- Dentro da pasta, `dialect.groovy` e os JARs são opcionais, cada um independente do outro.
- Como o MCP sabe a qual banco a pasta pertence antes de compilar o script, não existe conflito entre scripts.

### 5.3 Resolução do dialeto (por conexão)

1. A pasta do banco (5.2) tem `dialect.groovy` → usa o script (mesmo que o banco seja oficial).
2. Senão, o par provider/driver pertence a um banco oficial → usa o dialeto oficial.
3. Senão → a conexão fica **indisponível**, com a mensagem "nenhum dialeto para `<provider>/<driver>`; crie `databases/<provider>/dialect.groovy`" (ou com a subpasta do driver, no caso do `generic`).

Não existe fallback automático para o dialeto genérico **(decidido)**. Motivo: em vários drivers o `setReadOnly(true)` do JDBC é só uma dica (o caso do Oracle), e um banco desconhecido poderia aceitar efeitos colaterais que o MCP não conhece. Criar o script é a declaração consciente de que aquele banco se comporta como o genérico.

O mapeamento "pares provider/driver do DBeaver → dialeto oficial" é tarefa do construtor, levantado a partir dos `plugin.xml` do DBeaver. O mínimo: `postgresql`/`postgres-jdbc` + `postgresql`/`postgresql`, `oracle`/`oracle_thin`, e para o Firebird o provider próprio `jaybird`/`jaybird` (plugin `org.jkiss.dbeaver.ext.firebird`) + `generic`/`firebird_jaybird` + `generic`/`firebird_jaybird3`. Atenção aos homônimos no `generic` (`generic`/`postgresql`, `generic`/`oracle`): por padrão **não** contam como oficiais **(escolha do desenho)**, já que não são o driver que os dialetos oficiais testam.

### 5.4 Resolução do driver JDBC (por conexão)

| | 1º | 2º | 3º |
|---|---|---|---|
| **Oficial** | JARs na pasta do banco (5.2) | driver embutido | — |
| **Comunidade** | JARs na pasta do banco (5.2) | arquivos do driver segundo o `drivers.xml` do DBeaver | conexão indisponível, com erro |

- **Oficiais usam sempre o driver embutido**, a menos que o usuário coloque JARs na pasta do banco **(decidido)**. Override num oficial gera aviso no log ("combinação não testada").
- Driver e dialeto são independentes: um script que substitui o dialeto oficial continua usando o driver embutido se a pasta não tiver JARs.
- Todos os JARs da pasta entram no classloader daquele driver.
- A leitura do `drivers.xml` e a resolução dos caminhos dos JARs (`${drivers_home}`, `${dbeaver_home}`) já existem na `dbeaver-config` (`DBeaverDriverImpl`).
- **Cada driver tem seu próprio classloader**, isolado, com todos os arquivos do driver. Duas versões do mesmo driver não colidem.
- O nome da classe do driver, para bancos da comunidade, vem do `drivers.xml`.
- A mensagem do erro do 3º caso diz qual driver faltou e as duas saídas: abrir a conexão uma vez no DBeaver (para ele baixar o driver) ou colocar o JAR na pasta do banco.
- Limitações conhecidas: o `drivers.xml` só lista drivers já baixados ou editados no DBeaver; drivers com `${dbeaver_home}` exigem saber onde o DBeaver está instalado (o caminho é opcional na `dbeaver-config`). Em ambos os casos a conexão cai no erro do 3º caso **(a verificar: como detectar a pasta de instalação do DBeaver em cada sistema)**.

## 6. Scripts Groovy

### 6.1 Onde ficam

`dialect.groovy` dentro da pasta do banco, em `databases/` na instalação do MCP (seções 5.2 e 9.1). Nenhum outro lugar é lido.

### 6.2 Contrato

Um script é avaliado e deve retornar (última expressão) uma instância de `Dialect` do `dbpeek`. A qual banco ele vale é dado pela pasta, não pelo script. O MCP fornece uma classe base para scripts:

```groovy
// databases/mysql/mariaDB/dialect.groovy
import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

class MariaDbDialect extends GenericDialectScript {}
new MariaDbDialect()
```

- `GenericDialectScript` herda o comportamento do `GenericDialect` do `dbpeek` (que é um `record` e não pode ser estendido). A classe do driver vem do `drivers.xml` (ou do driver embutido, para oficiais); o autor não repete.
- **O script é compilado com o classloader do driver daquela conexão**, então pode importar e usar classes do driver diretamente (ex.: `value instanceof com.mysql.cj.jdbc.Blob`) **(decidido, pela escolha da pasta única)**. Consequência: o script de uma pasta é compilado uma vez por driver resolvido; se pastas genéricas (`databases/mysql/`) atenderem drivers diferentes, o mesmo script pode ser compilado mais de uma vez.
- A classe base oferece um método sobrescrevível para montar a URL de túnel SSH (seção 11).
- O autor pode sobrescrever qualquer método do `Dialect`: `forbiddenFunctions`, `beginReadOnlyTransaction`, `normalizeValue`, `classify`, `accepts` e as propriedades de conexão forçadas (seção 10). O guia de autores pede que cada script pesquise se o driver do seu banco tem propriedade de read-only e a declare.
- **Conversão de tipos exóticos é requisito** **(decidido)**: é o motivo de ser Groovy e não um descritor.
- **Um script pode substituir um dialeto oficial por completo, por conta e risco do usuário** **(decidido)**. Sem trava nem opção para habilitar. O script pode, se quiser, obter o dialeto oficial embutido e delegar para ele (ex.: só mudar `normalizeValue` e manter a lista de funções proibidas) **(escolha do desenho)**.
- Substituição de um oficial é registrada no log na subida e aparece na listagem como origem `override`.

### 6.3 Erros

- Script que não compila, lança exceção ou não retorna um `Dialect`: é ignorado, o erro vai para o log, e as conexões daquele banco aparecem como indisponíveis com o motivo. O servidor continua de pé.
- Scripts são compilados na subida (para que `list_available_connections` já mostre erros de compilação), depois de resolver o driver de cada conexão.

### 6.4 Compatibilidade

A interface `Dialect` do `dbpeek-api` passa a ser API pública para terceiros. Mudanças incompatíveis nela quebram scripts da comunidade e precisam seguir SemVer.

## 7. Segurança (modelo read-only)

- **As quatro camadas do `dbpeek` ficam como estão** **(decidido)**: guarda léxica (um comando, primeiro token em `SELECT`/`WITH`/`EXPLAIN`/`SHOW`/`VALUES`), guarda sintática (JSqlParser + funções proibidas do dialeto), transação read-only, rollback/timeout/limite de linhas. Elas já recusam `COMMIT`, `SET TRANSACTION READ WRITE`, CTEs que modificam dados, `FOR UPDATE` e múltiplos comandos no mesmo texto.
- **Sem lista de palavras proibidas.** A guarda léxica já cobre o `DROP` digitado como comando; o único caso extra (SQL dentro de string passada a uma função desconhecida) seria contornável por concatenação e geraria falsos positivos.
- **Sem verificação de permissão do usuário do banco.**
- **Vários comandos por chamada chegam como lista**, nunca como um texto separado por `;`. Cada item passa sozinho pelas guardas. (O servidor Postgres de referência da Anthropic foi quebrado justamente por aceitar `COMMIT; DROP SCHEMA public CASCADE;` num texto só.)
- **Scripts só da pasta de instalação**, nunca do PWD (seção 9.1). Scripts e drivers são código arbitrário rodando com as senhas decifradas do DBeaver em memória.
- **Propriedades de read-only do driver**, forçadas pelo dialeto (seção 10 e 7.1), reforçam a camada 3 do `dbpeek`. Não são camada nova nem substituem as guardas.
- O README recomenda, com destaque, conectar com um usuário de banco que só tem `SELECT`: é a única garantia absoluta. Também documenta honestamente o que não é coberto (a seção "What it does not cover" do `dbpeek` serve de base) e aponta o `DialectContractTest` do `dbpeek-testkit` para autores de dialetos.

### 7.1 Propriedades de read-only dos drivers oficiais

Pesquisa feita em 2026-12-12 na documentação de cada driver. Os valores finais e o efeito real de cada um precisam ser confirmados nos testes de contrato do `dbpeek` contra bancos reais **(a verificar)**.

- **PostgreSQL (pgjdbc):** `readOnly=true` (conexão em modo read-only) e `readOnlyMode=always`. Pela documentação do pgjdbc, com `always` o driver põe a sessão em `READ ONLY` quando o autocommit está ligado e manda `BEGIN READ ONLY` quando está desligado; o padrão (`transaction`) só age com autocommit desligado, e `ignore` desliga o efeito. Avaliar também a propriedade `options` com `-c default_transaction_read_only=on`, que liga o read-only no servidor desde o início da sessão (contornável por `SET`, que a guarda léxica já barra).
- **Firebird (Jaybird):** `setReadOnly(true)` já gera transação com `isc_tpb_read`. Além disso, o Jaybird permite sobrescrever, por propriedade de conexão, o mapeamento de cada nível de isolamento (`TRANSACTION_READ_COMMITTED`, `TRANSACTION_REPEATABLE_READ`, `TRANSACTION_SERIALIZABLE`) para um TPB; trocar `write` por `read` nessas três faz toda transação da conexão ser read-only no próprio motor, mesmo que algo desligue o `setReadOnly`. Não cobre o `GEN_ID`, que não é transacional.
- **Oracle (ojdbc):** nenhuma propriedade encontrada. O `setReadOnly(true)` deixou de gerar transação read-only a partir do driver 12c (antes, no 9i/10g, gerava). O único mecanismo continua sendo `SET TRANSACTION READ ONLY`, que o dialeto do `dbpeek` já emite. O Oracle não ganha nada com este gancho.

## 8. Tools MCP

Duas tools **(decidido)**. Nomes mantidos da versão atual para não quebrar hábitos e prompts dos usuários **(escolha do desenho)**.

### 8.1 `list_available_connections`

- **Não abre conexão com banco nenhum** **(decidido)**. Só lê arquivos locais.
- Para cada conexão do DBeaver, de todos os projetos (seção 8.3): nome, projeto, tipo de banco (provider), id do driver, URL, se usa SSH, disponível ou não, e, se não, o motivo (sem dialeto, driver não encontrado, script com erro).
- Origem do dialeto (`oficial` / `script`) e do driver (`embutido` / `DBeaver` / `override`).
- Conexões com SSH que antes eram filtradas (chave pública) passam a aparecer, já que o SSH completo é suportado.

### 8.2 `execute_read_only_query`

Entrada:
- `connectionName`: nome da conexão.
- `statements`: lista de comandos SQL **(decidido: vários por chamada)**.
- `timeoutInSeconds` (opcional): padrão 30 (padrão do `dbpeek`).
- `maxRows` (opcional): padrão **200** por comando **(decidido)**; o agente pode aumentar até um teto configurável **(decidido)**. Valor do teto padrão: 5000 **(escolha do desenho)**.

Comportamento:
- Cada comando roda isolado no `dbpeek` (sua própria transação read-only e rollback). Um comando com erro não impede os outros.
- A conexão (e o túnel SSH) é aberta na primeira consulta e reaproveitada nas seguintes; reconexão automática se cair. Política de ociosidade fica com o construtor.

Saída (por comando, na ordem recebida), compacta:

```json
{
  "results": [
    { "columns": ["id", "nome", "ativo"],
      "rows": [[1, "Ana", true], [2, "Bruno", false]],
      "truncated": true,
      "rowLimit": 200 },
    { "error": { "kind": "SYNTAX", "message": "...", "rejectedBy": null } }
  ]
}
```

- Colunas uma vez, linhas como listas **(escolha do desenho)**.
- `truncated` explícito quando o limite cortou o resultado.
- Erros classificados com o `ErrorKind` do `dbpeek` (via `classify` do dialeto) ou, quando recusado por uma guarda, a camada (`GuardLayer`) e o motivo.
- Serialização dos tipos do `dbpeek` (`LocalDate`, `OffsetDateTime`, `byte[]`...) para JSON fica com o construtor (sugestão: ISO-8601 para datas e Base64 para binários).

### 8.3 Projetos do DBeaver

- O MCP lê as conexões de **todos os projetos** do workspace do DBeaver, não só do `General` **(decidido)**. Cada projeto tem sua pasta `.dbeaver/` com `data-sources*.json` e `credentials-config.json` próprios.
- `connectionName` aceita o nome da conexão quando ele é único entre todos os projetos, e `<projeto>/<conexão>` sempre (obrigatório quando o nome se repete). A listagem mostra o nome qualificado quando há repetição **(escolha do desenho)**.
- Descobrir os projetos: pastas do workspace com `.dbeaver/`. Projetos ligados de fora do workspace (o DBeaver/Eclipse permite) ficam com o construtor investigar.

## 9. Instalação, configuração e distribuição

### 9.1 Layout da instalação

```
dbeaver-mcp/
├── bin/dbeaver-mcp, bin/dbeaver-mcp.bat   ← comando configurado no cliente MCP
├── runtime/                                ← Java gerado com jlink
├── app/                                    ← aplicação Quarkus (fast-jar)
└── databases/                              ← uma pasta por banco: dialect.groovy e/ou JARs (vazia por padrão; seção 5.2)
```

- A pasta `databases/` é localizada **a partir do diretório de instalação** (onde o executável/aplicação está), **nunca do PWD** **(escolha do desenho, aceita pelo Felipe)**. O cliente MCP inicia o processo a partir do projeto aberto; ler do PWD deixaria qualquer repositório injetar scripts.
- Os caminhos dos arquivos do DBeaver (`data-sources.json`, `credentials-config.json`, `drivers.xml`, pasta de drivers, pasta de instalação do DBeaver) continuam sobrescrevíveis por argumento de linha de comando, como hoje, com os padrões por sistema operacional da `dbeaver-config`.
- Limites (`maxRows` teto, timeout padrão) também configuráveis por argumento **(escolha do desenho)**.

### 9.2 Distribuição

- **jlink nas três plataformas** **(decidido)**: um zip por plataforma — Windows x64, Linux x64, macOS ARM **(escolha do desenho)**.
- **macOS marcado como experimental** no README **(decidido)**, com o comando `xattr -dr com.apple.quarantine dbeaver-mcp/` documentado (o Gatekeeper bloqueia binários não assinados baixados pelo navegador; assinar/notarizar exige conta paga da Apple e fica fora).
- **Conjunto de módulos do jlink (a verificar, POC):** drivers da comunidade são carregados em runtime e o jlink não consegue descobrir os módulos que eles usam. A POC compara o tamanho de um runtime com margem generosa (`java.sql`, `java.naming`, `java.management`, `java.security.jgss`, `java.scripting`, módulos de criptografia, etc.) com um JRE completo. Se a diferença for pequena, embute-se o conjunto completo de módulos.
- Release via GitHub Actions em matriz (Windows, Linux, macOS). Cada runner gera o zip da própria plataforma e roda um **teste de fumaça** antes de publicar: extrai o zip, sobe o servidor pelo `bin/` como um cliente MCP faria, chama `list_available_connections` com uma configuração falsa do DBeaver e executa uma consulta num banco local (ex.: Postgres instalado no runner). Os runners macOS do GitHub não têm Docker, por isso o teste de fumaça não usa Testcontainers.
- O release substitui o esquema atual (`run.sh`/`run.bat` baixando JRE na primeira execução).

## 10. Mudanças necessárias nas bibliotecas

**`dbpeek` (obrigatório):**
- O `DriverConnector` carrega o driver com `Class.forName(dialect.driverClassName())`, que não enxerga JARs carregados em classloader separado. O `dbpeek` precisa aceitar um `Driver` já instanciado (ou um classloader) fornecido por quem chama. Forma exata da API fica com o construtor, respeitando o princípio do `dbpeek` de que o chamador não desliga guardas.
- O `ConnectionSpec` só repassa `user` e `password`. Conexões do DBeaver podem ter propriedades extras do driver (SSL, `internal_logon` do Oracle, etc.); o `ConnectionSpec` precisa aceitar propriedades adicionais.
- **Novo método no `Dialect`: propriedades de conexão forçadas** **(decidido)**. O dialeto devolve propriedades do driver que são aplicadas sempre, por cima das que vierem do DBeaver, para que o próprio driver ou o motor do banco imponha o read-only, e não só o `setReadOnly(true)` do JDBC (que é só uma dica). Padrão: nenhuma. Os dialetos oficiais passam a declarar as suas (seção 7.1), e cada script da comunidade declara as do seu banco. Exemplo de script para SQLite: `open_mode=1` (abre o arquivo somente leitura pelo sistema operacional).
- Release novo do `dbpeek` com essas mudanças, seguindo SemVer (o projeto está em `0.x`).

**`dbeaver-config` (se necessário):** já lê conexões, credenciais, tipo de autenticação SSH (`PASSWORD`, `PUBLIC_KEY`, `AGENT`), quantidade de jump servers e o `drivers.xml`. Ajustes que o construtor encontrar entram como release dela. Prováveis: ler vários projetos e vários `data-sources*.json` (seção 8.3), dados de chave/passphrase SSH e jump servers completos, detecção da pasta de instalação do DBeaver, e os campos `host`/`port`/`database` da conexão para remontar a URL do túnel.

## 11. SSH

- Suporte completo **(decidido)**: senha; chave privada com e sem passphrase; agente SSH; jump servers (um ou mais saltos).
- Túnel aberto na primeira consulta à conexão e reaproveitado.
- **URL com túnel** **(escolha do desenho)**: o MCP remonta a URL JDBC apontando para a porta local do túnel a partir dos campos `host`/`port`/`database` da conexão e do modelo de URL do driver no DBeaver (`sampleUrl` do `drivers.xml`/`plugin.xml`), como o próprio DBeaver faz. Conexões configuradas com URL manual usam substituição de host/porta na URL. A classe base dos scripts tem um método sobrescrevível para formatos que nenhuma das duas formas cobre. A função atual (`JdbcUrlUtils`, uma regex só) não serve: falha em Oracle `@host:port:SID` e Firebird `host/port:path`.
- **(a verificar)** Quais formatos de chave a biblioteca SSH aceita (OpenSSH, PEM, PuTTY `.ppk`) e como o agente SSH funciona no Windows (OpenSSH agent via named pipe, Pageant). A escolha da biblioteca (a atual usa `com.github.mwiede:jsch`; Apache MINA SSHD é a alternativa) fica com o construtor, com base nessa verificação.
- Falha no túnel afeta só aquela conexão e volta como erro na consulta.

## 12. Testes

Requisito **(decidido)**: testes automatizados garantindo os cenários abaixo em cada banco oficial e versão, mais testes com SSH. Todos rodam no CI contra bancos reais via Testcontainers (Linux). Nada é considerado suportado sem passar nesta matriz.

### 12.1 Matriz de bancos

| Banco | Versões testadas | Imagem sugerida (o construtor confirma) |
|---|---|---|
| Oracle | 11g **e** a última **(decidido)** | `gvenzl/oracle-xe:11` e `gvenzl/oracle-free` (última) |
| PostgreSQL | a mais antiga ainda suportada pela comunidade e a última **(escolha do desenho; o Felipe não fixou versões)** | `postgres:<versão>` |
| Firebird | 2.5 **e** a última **(decidido)** | `jacobalberty/firebird:2.5-ss` e `firebirdsql/firebird` (última) |

- **Um único driver embutido por banco precisa funcionar com as versões testadas** **(a verificar)**. Riscos conhecidos: os drivers Oracle mais novos suportam oficialmente só bancos mais recentes, e o README atual promete Oracle 11+; o projeto atual já precisou rebaixar o Jaybird (v5) por compatibilidade com Firebird. Se nenhuma versão de driver cobrir as duas pontas de um banco, isso volta para o Felipe decidir antes de seguir (ex.: driver diferente por versão de banco, ou subir a versão mínima).
- A matriz roda **nos dois repositórios**: no `dbpeek` (testes de contrato do dialeto) e no `dbeaver-mcp` (ponta a ponta).

### 12.2 Cenários por banco e versão

**Garantia read-only** (no `dbpeek`, via `DialectContractTest`, conferindo **no banco** que nada mudou):
- DML e DDL diretos (`INSERT`, `UPDATE`, `DELETE`, `MERGE`, `CREATE`, `DROP`, `TRUNCATE`, `GRANT`...).
- Saída da transação: `COMMIT`, `ROLLBACK`, `SET TRANSACTION READ WRITE`, `COMMIT; DROP ...` num texto só.
- CTE que modifica dados, `SELECT ... INTO`, `FOR UPDATE`, `EXPLAIN ANALYZE` de escrita.
- Funções da lista de proibidas de cada dialeto, nas formas com e sem aspas e qualificadas.
- Sequences/generators (`nextval`, `NEXT VALUE FOR`, `GEN_ID`).
- Casos documentados como não cobertos (transação autônoma no Oracle, `GEN_ID` dentro de função no Firebird): um teste que **documenta** o comportamento real, para que uma mudança nele seja percebida.
- Efeito das propriedades de read-only forçadas (seção 7.1): com as propriedades e com o `setReadOnly` desligado à força, a escrita continua recusada.

**Leitura** (no `dbeaver-mcp`, ponta a ponta):
- Conversão de todos os tipos de coluna relevantes de cada banco (numéricos, texto, datas com e sem fuso, binários, LOBs, booleanos, nulos, e tipos específicos como `INTERVAL`, `JSON`, `XMLTYPE` e arrays do Postgres).
- Limite de linhas: padrão 200, aumento pelo agente até o teto, `truncated` correto.
- Timeout.
- Vários comandos numa chamada, com um deles falhando.
- Classificação de erros (sintaxe, objeto inexistente, timeout, recusa por guarda).

### 12.3 SSH

Bancos e servidores SSH em contêineres numa rede Docker compartilhada, com o banco acessível **só** através do SSH.

- Autenticação: senha; chave sem passphrase; chave com passphrase; formatos OpenSSH e PEM (e PuTTY `.ppk`, se a biblioteca suportar); agente SSH (no Linux, via `ssh-agent`).
- Jump servers: um salto e dois saltos.
- URL de túnel para cada formato: Postgres; Oracle por serviço e por SID; Firebird com caminho e com alias. Executado contra cada banco da matriz, pelo menos na versão mais nova.
- Falhas: senha errada, chave errada, servidor SSH fora do ar, túnel que cai entre duas consultas (reconexão).
- Limitação: o agente SSH do Windows (named pipe / Pageant) não roda em contêiner Linux; fica coberto no runner Windows se viável, ou documentado como não testado.

### 12.4 Demais testes

- Testes de unidade e integração do MCP, incluindo o protocolo MCP via STDIO (subir o servidor e chamar as duas tools).
- Carregamento de scripts: script válido, com erro de compilação, sem retornar `Dialect`, pasta de provider vs. pasta de driver, provider `generic` sem subpasta, script importando classe do driver, override de oficial.
- Leitura de vários projetos e nomes repetidos entre projetos.
- Resolução de driver: override, embutido, `drivers.xml`, não encontrado.
- Teste de fumaça do zip em cada plataforma (seção 9.2).

## 13. Projeto e build

- Reescrita **do zero, num branch novo**, no repositório `dbeaver-mcp`, substituindo a aplicação Spring **(escolha do desenho)**. Nada do código Spring é reaproveitado diretamente; o que ele fazia de valioso já está nas bibliotecas.
- **Maven**, como as duas bibliotecas, em vez do Gradle atual **(escolha do desenho)**.
- Extensão MCP: `io.quarkiverse.mcp:quarkus-mcp-server-stdio` (aceita `List<String>` como parâmetro de tool; redireciona log para stderr).
- **(a verificar)** Groovy (`GroovyClassLoader`/`GroovyShell`) rodando com o classloader do Quarkus em modo JVM, e a versão do Groovy compatível com a versão de Java escolhida.
- As conexões não usam o datasource do Quarkus (Agroal), que é configurado em tempo de build; o `dbpeek` abre as conexões direto pelo driver.

## 14. O que fica para o construtor

- Forma exata das mudanças de API do `dbpeek` (seção 10).
- Mapeamento completo de pares provider/driver do DBeaver para os dialetos oficiais (mínimo na seção 5.3).
- Política de ociosidade/reconexão de conexões e túneis.
- Serialização JSON dos tipos de valor.
- Escolha da biblioteca SSH, após a verificação.
- Nomes de argumentos de linha de comando.
- Estrutura de pacotes do projeto Quarkus.
- Versão do Java (a atual usa 25; o `dbpeek` exige 17+).

## 15. Verificações e POCs pendentes

1. jlink: conjunto de módulos e tamanho (seção 9.2).
2. Groovy + classloader do Quarkus (seção 13).
3. SSH: formatos de chave e agente no Windows (seção 11).
4. Detecção da pasta de instalação do DBeaver por sistema (seção 5.4).
5. Efeito real das propriedades de read-only de Postgres e Firebird, nos testes de contrato (seção 7.1).
6. Versão de driver embutido que cubra Oracle 11g e a última, e Firebird 2.5 e a última (seção 12.1).
