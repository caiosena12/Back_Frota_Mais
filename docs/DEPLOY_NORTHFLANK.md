# Frota+: deploy de homologação na Northflank

Registro do deploy feito em 27 e 28/11/2026. A API roda na Northflank e usa o banco da
branch de homologação do Neon. Referência genérica de variáveis, banco e smoke test:
[`DEPLOYMENT_PRODUCTION.md`](DEPLOYMENT_PRODUCTION.md). Contratos:
[`RELEASE_HANDOFF.md`](RELEASE_HANDOFF.md).

Aqui não há credenciais, URLs de conexão nem tokens. Os valores ficam só no painel da
Northflank e nos arquivos locais ignorados pelo Git.

## 1. Arquitetura

```
Navegador ──HTTPS──> Vercel (Angular)            ← FROTA_API_URL ainda não configurada
    │
    └──HTTPS + JWT──> Northflank (API Spring Boot, container)
                          ├──TLS verify-full──> Neon (PostgreSQL 18.7, branch de homologação)
                          └──587 STARTTLS obrigatório──> Brevo (SMTP)
Código: GitHub (main) ──build manual por SHA──> imagem ──> Northflank
```

O plano anterior ([`PLANO_DEPLOY_VERCEL_CLOUD_RUN_NEON.md`](PLANO_DEPLOY_VERCEL_CLOUD_RUN_NEON.md))
previa o Cloud Run. A hospedagem escolhida foi a Northflank; o restante do plano (Neon,
Brevo, CORS direto, sem rewrite na Vercel) continua valendo.

## 2. Recursos

| Recurso | Valor |
|---|---|
| Team | `frota-mais-api` (plano Pay as you go) |
| Projeto / ambiente | `default` (Default) |
| Região | `southamerica-east` (Osasco), cluster `nf-southamerica-east` |
| Serviço | `frotamais-api-hml`, tipo **Combined** (build e deploy no mesmo serviço), o único do projeto |
| URL pública | `https://p01--frotamais-api-hml--hn7fxvh6c8pw.code.run` |
| Secret Group | `frotamais-api-hml-secrets`, tipo runtime (não vai para o build), restrito ao serviço `frotamais-api-hml` |
| Repositório | `caiosena12/Back_Frota_Mais`, branch `main`, GitHub App com acesso só a este repositório |
| Banco | Neon, projeto `frotamais-producao`, branch `frotamais-pg18-validacao`, banco `frotamais_producao`, role `frotamais_backend_hml`, endpoint direto (sem `-pooler`) |

Não há banco, volume, job, addon, pipeline nem egress gateway na Northflank.

## 3. Configuração do serviço

| Item | Valor |
|---|---|
| Build | Dockerfile da raiz (`/Dockerfile`, contexto `/`), BuildKit, plano `nf-compute-800-8` |
| Deploy | Plano `nf-compute-50` (0,5 vCPU, 1 GB), 1 instância |
| Porta | `p01`, 8080, HTTP, pública. HTTPS automático da Northflank; `http://` responde `301` para `https://` |
| Startup probe | `GET /actuator/health/liveness`, atraso 10 s, a cada 10 s, até 24 falhas (cerca de 4 min) |
| Readiness | `GET /actuator/health/readiness`, atraso 5 s, a cada 10 s, 3 falhas |
| Liveness | `GET /actuator/health/liveness`, atraso 5 s, a cada 15 s, 4 falhas |
| CI | **Desligado** (`disabledCI: true`): push na `main` não dispara build |
| CD | Ligado: só publica builds iniciados manualmente |
| Scan da imagem | Desligado (custo não documentado) |

A subida leva cerca de 26 a 29 s com 0,5 vCPU (9 s no notebook). A startup probe evita que
a liveness reinicie o container antes disso.

## 4. Variáveis (só os nomes)

| Onde | Variáveis |
|---|---|
| Secret Group `frotamais-api-hml-secrets` | `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET` |
| Ambiente do serviço | `SPRING_PROFILES_ACTIVE`, `PORT`, `DB_NOME_PRODUCAO`, `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE`, `CORS_ORIGENS_PERMITIDAS` |
| Ambiente do serviço (SMTP) | `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED`, `EMAIL_REMETENTE`, `CONVITE_URL_ATIVACAO` |

Valores não secretos: `prod`, `8080`, `frotamais_producao`, `5`,
`https://front-frota-mais.vercel.app`, `smtp-relay.brevo.com`, `587`, `true` (os três
`..._SMTP_*`) e `https://front-frota-mais.vercel.app/ativar-conta`.

`DB_URL` termina em `/frotamais_producao?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory`.
O `DefaultJavaSSLFactory` valida o certificado do Neon pelo truststore do Java, sem arquivo
de certificado no container.

**Por que o SMTP ficou no ambiente do serviço e não no Secret Group:** na API e na CLI da
Northflank, enviar `secrets.variables` (ou `runtimeEnvironment`) num `PATCH` **substitui o
conjunto inteiro**. Acrescentar uma variável ao grupo exige ler o grupo, juntar e reenviar,
e os valores do grupo não devem ser baixados. O ambiente do serviço também é criptografado
e só chega a este serviço. Para mover o SMTP para o grupo, edite pelo painel
(**Secrets → frotamais-api-hml-secrets → Edit**), que acrescenta sem apagar.

### Cuidados ao alterar variáveis

- `nf patch service combined ... runtimeEnvironment` substitui **todas** as variáveis do
  serviço: envie o conjunto completo.
- A resposta desse comando traz os valores **sem redação**. Nunca a imprima nem a guarde em
  arquivo versionado. O MCP e o `nf get service` mostram `[REDACTED]`.
- Alterar as variáveis reimplanta o serviço sozinho (cerca de 1 min, sem queda: o container
  antigo atende até o novo ficar pronto).

## 5. Como publicar uma versão nova

O CI está desligado; cada versão é publicada à mão, com o SHA conferido.

1. Confira `git status`, `git rev-parse HEAD origin/main` e se o commit já está no GitHub.
2. Inicie o build pelo commit exato: no painel, **Builds → Start build** com o SHA, ou pelo
   MCP `start_service_build` com `{"sha": "<40 caracteres>"}`.
3. Acompanhe o build e o deploy (`get_deployment_status`). O CD publica o build quando ele
   termina com `SUCCESS`.
4. Confira no log: `Perfil prod ativo; banco 'frotamais_producao'`, `Successfully validated
   N migrations`, `Schema "public" is up to date` (ou a migration nova aplicada) e
   `Started BackendApplication`.
5. Rode o smoke test da seção 7.
6. Registre a versão na seção 10 de `DEPLOYMENT_PRODUCTION.md`.

Migration nova: faça antes um snapshot da branch do Neon. As migrations só avançam.

## 6. Operação

| Ação | Como | Observação |
|---|---|---|
| Reiniciar | Painel ou MCP `restart_service` | Troca gradual, sem queda (testado em 28/11) |
| Pausar | Painel ou MCP `pause_service` | Para a cobrança do runtime; a URL deixa de responder |
| Retomar | Painel ou MCP `resume_service` | |
| Rollback | Novo build com o SHA anterior (seção 5) | Schema não volta: só com backup |
| Logs | Painel ou MCP `get_runtime_logs` | Não registram senha, token, link de convite nem credencial |

## 7. Verificação feita em 28/11/2026

Build `huge-light-1771`, commit `544a47b9eaba7e6a58ac30a522c601bf277ee23e`, imagem
`sha256:5e45d07dcd313c6718f35fd67abd65c4c7f210fa7d3c7beac39d49e9645c295e`, bases
`eclipse-temurin:21-jdk` e `21-jre` (Java 21.0.13), usuário `frotamais` (sem root).

| Verificação | Resultado |
|---|---|
| Readiness, liveness | `200 {"status":"UP"}` |
| `/actuator/health` | só `status` e nomes dos grupos |
| `/actuator/env`, `beans`, `heapdump`, `mappings` etc. sem token | `401` |
| Login inválido | `401` "E-mail ou senha inválidos." |
| JSON malformado | `400`, sem stack trace |
| Rota protegida sem JWT e com JWT falso | `401` |
| CORS da origem Vercel | `200` com `access-control-allow-origin` exato |
| CORS de outra origem | `403` "Invalid CORS request" |
| TLS | certificado válido; HTTP → HTTPS `301` |
| Banco | PostgreSQL 18.7, 12 migrations validadas, nenhuma pendente |
| Reinício | novo container saudável; antigo encerrado com "Graceful shutdown complete" |
| SMTP | convite real aceito pela Brevo (`201`, log "Convite de ativação enviado") e **entregue na caixa de entrada** do destinatário de teste; restrição de IP da Brevo não bloqueou |
| Ativação e login do motorista | **pendente**: depende do front-end (seção 9) |

Dados de teste na homologação (fictícios, criados com autorização): empresa
"Teste SMTP HML" com um DONO `@exemplo.test`, o caminhão `SMT1H23` e dois motoristas
convidados (um convite cancelado, outro pendente). As credenciais ficam só em
`contexto-local/`.

## 8. Custos (preços da conta em 27/11/2026)

| Item | Preço | Estimativa |
|---|---|---|
| Runtime `nf-compute-50` | US$ 0,017/h | cerca de US$ 12,2/mês ligado direto |
| Build `nf-compute-800-8` | US$ 0,20/h | menos de US$ 0,01 por build (cerca de 45 s) |
| Tráfego de saída | US$ 0,06/GB | desprezível nos testes |

Pay as you go, com billing threshold de US$ 50 (gatilho de fatura, **não** é teto de
gasto). Pause o serviço quando não houver testes para não pagar o runtime.

## 9. Pendências

1. **Vercel:** o front publicado lê a variável global `FROTA_API_URL` no build; sem ela,
   chama `/api` no próprio domínio, que responde `404`. Configure
   `FROTA_API_URL=https://p01--frotamais-api-hml--hn7fxvh6c8pw.code.run` e refaça o deploy.
   Nenhum segredo vai para a Vercel.
2. **Teste da ativação pelo front-end:** depois do item 1. Se o convite pendente expirar,
   reenvie com `POST /api/motoristas/{id}/convite` (o link anterior deixa de valer).
3. **Chave SMTP:** a chave em uso é a que já existia no ambiente local. Gere uma nova na
   Brevo antes de uso real e troque `SPRING_MAIL_PASSWORD`.
4. **Remetente `@gmail.com` pela Brevo:** entregou na caixa de entrada no teste, mas pode
   cair no spam (DMARC). Para produção, use um domínio próprio autenticado (SPF e DKIM).
5. **Produção real:** este ambiente é de homologação. Banco de produção, domínio e LGPD
   continuam pendentes (`DEPLOYMENT_PRODUCTION.md`, seções 8 e 9).
