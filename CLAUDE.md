# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Frota+ é a API REST de um sistema multiempresa de gestão financeira para transporte rodoviário de cargas. Responda em português.

- **Código e Git:** fonte de verdade sobre o que existe.
- **`docs/CONTEXTO_FROTA_MAIS.md`:** contexto técnico, roadmap (seção 6.6) e pendências (Anexo A); as seções 0.7 (22/12/2026), 0.6 (28/11/2026), 0.5 (26/11/2026) e 0.4 (11/11/2026) resumem o estado atual e prevalecem sobre trechos antigos. Também é a referência de regras de negócio quando o documento privado abaixo não existir no clone. Leia as seções relevantes antes de tocar em um domínio. Se divergir do código, reporte; não ajuste um para coincidir com o outro.
- **`docs/API.md`:** endpoints, permissões e códigos de resposta. Atualize junto com qualquer mudança de contrato.
- **`contexto-local/`:** privado, ignorado pelo Git e presente só em alguns clones. Nunca copie o conteúdo para arquivos versionados. O repositório é **público**.
- **`contexto-local/REGRAS_DE_NEGOCIO_FROTA_MAIS.md`:** se existir neste clone, leia antes de qualquer trabalho que envolva regras de negócio. Nesse caso, ele é a fonte de verdade das decisões de negócio e prevalece sobre regras mais antigas deste arquivo e do `docs/CONTEXTO_FROTA_MAIS.md`, que continua valendo para arquitetura, implementação e roadmap técnico. Regras que o documento marca como pendentes precisam ser discutidas com o proprietário antes de qualquer implementação.

## Comandos

### Ambientes

- **Principal (desde 26/11/2026): Windows**, com VS Code, Claude Code, PowerShell (Git Bash para os `.sh`), Eclipse Temurin JDK 21 (padrão do sistema; o Java 17 continua instalado e não deve ser removido), PostgreSQL 16 local e Maven Wrapper 3.10.0. É onde se desenvolve, executa o backend, faz build e roda testes.
- **Alternativo:** GitHub Codespaces (Linux, Java 21, PostgreSQL 16 em `localhost:5432`), quando houver cota disponível.
- **Sincronização:** GitHub. Não trabalhe nos dois clones ao mesmo tempo sem sincronizar. Antes de começar em um deles, confira `git status` e se ele está atualizado com `origin/main`. Arquivos ignorados (`.frotamais-*.env`, `contexto-local/`) não viajam pelo Git: cada ambiente tem os seus.

**PostgreSQL do Windows:** serviço `postgresql-x64-16` (início automático), escutando **só em `127.0.0.1` e `::1`** (`listen_addresses = 'localhost'`; nunca `*`, nunca liberar a 5432 na rede ou no firewall). `psql` em `C:\Program Files\PostgreSQL\16\bin`, no PATH do usuário. Bancos: `frotamais_test_flyway` (só a suíte) e `frotamais_dev_local` (API local). O `frotamais` não existe no Windows e não deve ser criado por padrão.

**Este processo do Claude Code** pode ter sido aberto antes de alguma mudança de PATH: confira `java -version`. Se aparecer 17, defina na sessão `$env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME','Machine').TrimEnd('\'); $env:Path = "$env:JAVA_HOME\bin;$env:Path"`.

Comandos do Maven Wrapper:

| Ação | Windows (PowerShell, principal) | Linux (Codespaces) |
|---|---|---|
| Validar o `pom.xml` | `.\mvnw.cmd validate` | `./mvnw validate` |
| Build sem testes | `.\mvnw.cmd clean package -DskipTests` | `./mvnw clean package -DskipTests` |
| Subir a API na 8080 | `.\run-dev-frotamais.ps1` (banco `frotamais_dev_local`; `-Email captura\|smtp\|nenhum`) | `DB_URL=jdbc:postgresql://localhost:5432/frotamais ./run-dev-frotamais.sh` |
| Testar uma classe | `.\mvnw.cmd test -Dtest=SegurancaCaminhaoTest` | `./mvnw test -Dtest=SegurancaCaminhaoTest` |
| Testar um método | `.\mvnw.cmd test -Dtest=SegurancaCaminhaoTest#deveBloquearListagemSemToken` | `./mvnw test -Dtest=SegurancaCaminhaoTest#deveBloquearListagemSemToken` |
| Toda a suíte e build | `.\mvnw.cmd clean verify` | `./mvnw clean verify` |

**Inicializadores:** `run-dev-frotamais.ps1` (Windows) lê `.frotamais-jwt.env` e, com `-Email smtp`, `.frotamais-smtp.env` (ambos ignorados), sem imprimir valores; força `DB_URL` para `frotamais_dev_local` (recusa bancos com `test`), confere se o banco existe e se a 8080 está livre, e nunca liga SMTP e captura local juntos. `run-dev-frotamais.sh` (Bash) carrega `.frotamais-jwt.env`, exige `JWT_SECRET` e `DB_URL` e ativa o perfil `dev`. **Scripts `.sh`** rodam só em Bash (Git Bash, Codespaces ou WSL), nunca no PowerShell ou no `cmd`; são versionados com LF (`.gitattributes`). `DB_URL` é obrigatória em todos os perfis (o `dev` não tem banco padrão); `DB_USER`/`DB_PASSWORD` só têm padrão local no `dev`.

**Segredos locais:** `.frotamais-jwt.env` (chave JWT própria de cada ambiente; nunca reutilize a de outro ambiente nem a de produção) e `.frotamais-smtp.env` (Brevo, `docs/CONFIGURACAO_SMTP.md` seção 2.1). Nunca leia, imprima ou copie os valores; para conferir, use comparação sem saída (ex.: `cmp -s`) ou só os nomes das variáveis. A chave JWT antiga do commit `5af35d7` é pública para sempre: nunca a use.

Não há linter configurado.

### Testes e banco de dados

Os testes que sobem o contexto usam o banco exclusivo `frotamais_test_flyway`, nunca `frotamais`, `frotamais_dev_local` nem o antigo `frotamais_test` (que não é mais usado); os testes de unidade (ex.: `GuardaProducaoTest`, `PerfilDevBancoTest`) não abrem conexão. Não use `frotamais_test_flyway` para rodar a API manualmente. Precisam do Postgres ligado e do banco criado vazio (`CREATE DATABASE frotamais_test_flyway`); as migrations montam o schema, como no CI. `src/test/resources/config/application.properties` fixa a URL, e `GuardaBancoDeTeste` interrompe a execução se a conexão efetiva for outra. E-mails são capturados por `suporte/CaixaDeSaidaTeste`; nenhum teste usa SMTP.

- **Não enfraqueça esse isolamento:** não remova o guarda nem aponte os testes para `frotamais`.
- **Não execute sem autorização explícita** testes que gravam dados permanentes no banco de desenvolvimento.
- **Testes novos que gravam dados** devem usar `@Transactional`, para desfazer os registros ao final. Os testes de viagens herdam de `viagem/ApiViagemTeste`, que já faz isso e usa tokens reais.
- **Única exceção autorizada:** `viagem/ConcorrenciaViagemTest` desliga a transação do teste para gravar de verdade com requisições simultâneas, e no `@AfterEach` apaga só os registros da empresa que ele mesmo criou, depois de conferir `current_database()`. Não copie esse padrão sem nova autorização.
- **Armadilha do `@Transactional` no teste:** o serviço participa da transação do teste, então nada é gravado no banco até o fim do teste, e uma requisição recusada não sofre rollback antes da próxima chamada. Por isso os serviços validam antes de alterar a entidade. Erros que só aparecem na gravação, como uma FK violada, não são exercitados.

### `pom.xml`

O byte inicial antes de `<?xml`, que tornava o arquivo XML inválido, foi removido no commit `1d2b4bb`. O arquivo corrigido passou no Maven 3.9.9 e no 3.10.0, com LF e com CRLF. O Maven tolera no máximo 1 byte antes da declaração, e `\r\n` já são 2 (seção 6.3 do documento de contexto). Se aparecer de novo um erro de parsing como `Non-parseable POM`, investigue primeiro os bytes iniciais: `head -c 6 pom.xml | od -c`.

## Arquitetura

Monólito Spring Boot 4.1.1 na raiz do repositório, com pacotes por funcionalidade em `br.com.frotamais`. Cada funcionalidade segue Controller → Service → Repository, com entidade JPA separada de DTOs `record` (`XRequest`/`XResponse`) e nomes de domínio em português. Use `caminhao/` como molde.

**Fluxo de autenticação (atravessa `seguranca/` e `auth/`):**
1. `AuthService` valida a senha com BCrypt e `TokenService` emite um JWT HS256 com `sub`, `empresaId` e `perfil`.
2. A cada requisição, o `conversor()` de `SecurityConfig` recarrega o usuário do banco, exige que esteja ativo e compara o `empresaId` do token com o do banco.
3. As authorities `ROLE_*` vêm **do banco**, então desativar um usuário ou mudar o perfil vale na hora. A claim `perfil` não é usada para autorizar.

**Isolamento por empresa:** os serviços obtêm o `empresaId` de `UsuarioLogado`, nunca do JSON, e consultam por métodos como `findByIdAndEmpresaId`. Recurso de outra empresa responde `404`. Isso está garantido nos repositórios de `caminhao/`, `motorista/`, `manutencao/` e `viagem/` (a ativação de convite é pública e localiza o convite só pelo hash do token); nos lançamentos e na auditoria, o filtro é `viagem.empresa.id`. `JpaRepository` herda `findById`, `findAll` e `deleteById` sem filtro, então o compilador não protege você. Toda funcionalidade nova precisa de isolamento verificável em todas as consultas e operações. A entidade pode ter vínculo direto com a empresa ou pertencer a outra entidade que tenha esse vínculo, desde que a segurança seja garantida e comprovada por teste de isolamento com tokens reais.

**Acesso do MOTORISTA:** só aos caminhões vinculados a ele (`motorista_caminhoes`) e às viagens desses caminhões, conferido em `caminhao/AcessoCaminhao` e `ViagemService.exigirAcesso` (sem vínculo → `404`). Não vê custo, lucro, margem, indicadores, auditoria nem manutenções; não altera viagem encerrada, não cadastra histórica e não cancela. `@PreAuthorize` separa os perfis nos controllers; o vínculo é checado nos serviços.

**Erros:** um formato só, `{"status","erro","detalhes"}`, em `comum/ApiExceptionHandler` e `comum/RespostasSeguranca` (`401`/`403`). Código novo lança `RegraNegocioException` (`invalido`, `naoEncontrado`, `conflito`, `proibido`, `naoAutenticado`, `indisponivel`); não use `ResponseStatusException`.

**Schema:** versionado pelo Flyway (`src/main/resources/db/migration`), com `ddl-auto=validate`. Toda mudança de entidade exige uma migration nova (`V{n+1}__...`); nunca edite uma já aplicada. Valor novo em enum persistido exige atualizar o `CHECK` na migration. Bancos antigos e adoção do Flyway: `docs/MIGRATIONS.md` (o `frotamais` do Codespaces ainda não foi adequado; isso exige autorização).

**Viagens (`viagem/`):** cada frete é uma viagem, com deslocamento vazio opcional atribuído a ele. As fórmulas financeiras ficam só em `CalculadoraRentabilidade`, uma função pura testada sem banco. Não some os valores pagos no diesel como custo: eles só definem o preço médio. Sem referência de preço, o custo fica nulo, nunca zero. Detalhes em `docs/CONTEXTO_FROTA_MAIS.md`, seções 0.4 e 4.9.

Invariantes que não podem ser quebrados:
- **Períodos:** duas viagens do mesmo caminhão não se sobrepõem (datas inclusivas; em andamento = período aberto), e a checagem roda com o caminhão bloqueado. Única data compartilhável: o dia em que uma termina e a seguinte começa. Duas viagens não começam no mesmo dia, e por isso a data de início ordena as viagens do caminhão.
- **Ordem de bloqueio:** sempre caminhão → viagem.
- **Fotografia financeira:** frete encerrado (finalizado ou cancelado) devolve o resultado e a política de cálculo gravados no encerramento (`ResultadoConsolidado`), sem recalcular. Só uma correção explícita dele regrava a fotografia, com a política atual (`ViagemService.consolidar`), e a versão anterior é arquivada (`AuditoriaViagem`). Nunca recalcule outros fretes encerrados. Mudou uma fórmula? Troque `CalculadoraRentabilidade.VERSAO_POLITICA`.
- **Auditoria:** toda correção de viagem encerrada (da viagem ou de um lançamento) e toda inclusão em viagem cancelada passam por `AuditoriaViagem.registrar`, com o retrato dos campos antes e depois e o perfil de quem alterou. As tabelas de auditoria só recebem inclusões.
- **Preço de referência:** só de viagem que começou antes; nunca de uma posterior (vale para a viagem histórica).
- **Plausibilidade:** os limites ficam em `app.viagens.limites.*` (`LimitesPlausibilidade`), lidos a cada operação por `PoliticaCalculo.limites()`. Não espalhe constantes pelo código. Arla não tem limite de preço nem de tanque.
- **Viagem histórica** (`POST /api/viagens/historicas`): nasce finalizada, numa transação, com tudo validado antes de gravar.
- **Viagem encerrada:** finalizada não aceita `POST` de lançamento; cancelada aceita só do DONO (auditado, regrava a fotografia dela). Nenhuma aceita `DELETE` de lançamento, e o MOTORISTA não altera nenhuma. Cancelar é só do DONO, com motivo, a partir de viagem em andamento; a `dataFim` da cancelada é a data do cancelamento.
- **Canceladas no financeiro:** entram pelo mês da data do cancelamento, em bloco separado nos indicadores, e somam no `resultadoFinanceiroPeriodo`; nunca nos indicadores de desempenho dos fretes concluídos.
- **Abastecimento entre viagens:** pode ser anterior ao início da viagem, a partir do dia em que a anterior do caminhão terminou; pertence à seguinte. A data final da anterior não pode passar desses abastecimentos (`exigirSeguinteCompativel`). Sem viagem anterior (primeiro frete): aceito, sem limite de dias. A abertura aceita a lista `abastecimentos`, na mesma transação.
- **Despesa extra:** descrição livre. Não bloqueie palavras (alimentação inclusive) nem crie categorias ou classificação automática sem decisão de negócio.
- **Caminhão:** com viagem aberta não é inativado nem excluído. A exclusão é lógica (`EXCLUIDO`); caminhão excluído não entra em viagens novas nem recebe manutenções (só viagem histórica que terminou antes da exclusão), e seu histórico fica intacto.
- **Manutenção:** pertence ao caminhão, nunca a um frete; entra só nos indicadores do período e não altera nenhuma viagem.

**Spring Boot 4:** Jackson é 3.x (`tools.jackson.databind`), `@AutoConfigureMockMvc` fica em `org.springframework.boot.webmvc.test.autoconfigure` e `include-message` é `spring.web.error.*`. Não troque imports por memória do Boot 3.

**Testes:** `jwt()` do `spring-security-test` contorna o `conversor()`. Um teste com ele prova o `@PreAuthorize`, não o fluxo real.

**Produção:** perfil `prod` (`application-prod.properties`), com `seguranca/GuardaProducao` (fail-closed, antes do Flyway: exige `DB_NOME_PRODUCAO`, que não pode ser de desenvolvimento/teste/QA/homologação/integração/ensaio nem `frotamais`; a `DB_URL` tem de apontar exatamente para ele e o `current_database()` tem de confirmar; o Flyway só migra por esse mesmo `DataSource`, com `spring.flyway.url`/`user`/`password`/`driver-class-name` recusados e a identidade reconferida antes do `migrate` (a guarda é também o `FlywayMigrationStrategy`); recusa também CORS ausente e o `dev` junto; sem banco de produção contratado, o `prod` não sobe). Não afrouxe essa guarda para um ensaio passar. Ainda no `prod`: CORS por `CORS_ORIGENS_PERMITIDAS` (`seguranca/ConfigCors`) e `GET /actuator/health` público, sem detalhes. Deploy em `docs/DEPLOYMENT_PRODUCTION.md`; contratos congelados em `docs/RELEASE_HANDOFF.md`.

**Homologação publicada (Northflank):** serviço `frotamais-api-hml` (projeto `default`, Team `frota-mais-api`), banco na branch de homologação do Neon, SMTP da Brevo. Registro, variáveis e procedimentos em `docs/DEPLOY_NORTHFLANK.md`. Cuidados:
- **CI desligado:** publicar só por build manual com o SHA conferido, e só com autorização.
- **PATCH substitui tudo:** num `PATCH` da Northflank, `secrets.variables` e `runtimeEnvironment` substituem o conjunto inteiro. Para acrescentar uma variável, envie o conjunto completo do serviço (os valores não secretos estão no `docs/DEPLOY_NORTHFLANK.md`) ou edite pelo painel. Nunca baixe os valores do Secret Group.
- **Saída sem redação:** a resposta do `nf patch service` traz os valores sem redação. Nunca a imprima.

**Limite de tentativas:** `seguranca/LimitesTentativas` (por IP no `LimiteTentativasInterceptor`, por e-mail nas falhas do login), em memória; desligado na suíte (`app.tentativas.ativo=false` em `src/test/resources/config`) e ligado com limites pequenos nos testes dele. O login confere a senha contra um hash fictício quando não há senha, para não revelar contas pelo tempo. Detalhes em `docs/CONFIGURACAO_SMTP.md`.

**Datas:** `LocalDate` só aceita `AAAA-MM-DD` (`comum/ConfigJackson`); data com horário responde `400`, para a data real do lançamento nunca ser deduzida de um instante em UTC.

**Lacunas conhecidas:** o limite de tentativas é por instância (memória); trocar a senha não invalida os tokens já emitidos (valem até expirar, `JWT_HORAS`); só a homologação foi publicada (Northflank + Neon + Brevo); a produção real (banco próprio, domínio, chave SMTP nova e remetente de domínio) está a definir, e o front publicado na Vercel ainda não aponta para a API (`FROTA_API_URL`); o `frotamais` do Codespaces ainda não adotou o Flyway. O e-mail é único em todo o sistema.

**Regras permanentes do ambiente:** não modificar bancos persistentes sem autorização; testes só no banco isolado; variáveis sensíveis só em arquivos ignorados ou no painel de segredos; nunca publicar segredos; nada de deploy sem autorização; o back-end é a fonte da verdade de contratos e regras de negócio, e o front-end acompanha a versão do contrato HTTP (`docs/RELEASE_HANDOFF.md`: 1.2 publicada; 1.3 na branch `feat/pedagio-praca`, a publicar junto com o front). Toda mudança que afete o front-end é registrada lá antes de publicada.

## Modo de trabalho

**Autonomia:** tarefas pequenas e conhecidas, como corrigir um bug localizado, ajustar um teste ou escrever documentação dentro de um padrão existente. Faça, verifique e relate.

**Planejar e explicar antes de alterar:** funcionalidades novas, mudanças de arquitetura, modelo de dados, autenticação, autorização ou dependências. Apresente o diagnóstico e a proposta e aguarde aprovação. Se a tarefa depender de uma pendência do Anexo A, pergunte em vez de escolher.

**Sempre com autorização explícita:**
- Commit e push.
- Qualquer operação destrutiva no banco: `DROP`, `TRUNCATE`, `DELETE`, recriar schema ou volume, alterar credenciais.
- Alterar regras de negócio confirmadas ou permissões dos perfis.

**Proteção de dados:**
- Nunca leia, imprima ou copie `.frotamais-jwt.env` nem `.frotamais-smtp.env`.
- Ao consultar `usuarios`, não selecione `senha_hash`.
- Mantenha a porta 5432 privada.
- Não enfraqueça a validação do JWT, a checagem de usuário ativo, a comparação de `empresaId` ou os `@PreAuthorize`, nem mesmo para um teste passar.
- Antes de commitar, confira se nada de `contexto-local/` entrou no conteúdo.

**Antes de considerar concluído:**
- Rode as verificações que a mudança exige e informe o que rodou e o que não rodou.
- Não afirme comportamento sem evidência. Separe o verificado do presumido.
- Antes de alterar código existente, confira `git status` e `git diff`.
- Mantenha uma única instância do back-end na porta 8080.

**Commits:** separados por funcionalidade, no estilo `feat(auth): ...`, `feat(caminhoes): ...`, `chore(security): ...`, `test: ...`.

**Modo didático:** o responsável pelo projeto está aprendendo a stack. Em funcionalidades novas ou quando o tema for aprendizado, explique o porquê das decisões sobre Java, Spring Boot, segurança e arquitetura, com exemplos do domínio e comandos completos, prontos para colar. Em tarefas pequenas, seja breve.
