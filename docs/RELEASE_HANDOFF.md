# Frota+: handoff do release para o front-end

**Contratos: versão `1.3` (22/12/2026), ainda não publicada.** A `1.1` só **acrescentou**
o `429` (seção 1.1). A `1.2` troca o horário pela quilometragem no
abastecimento (seção 1.2). Em 26/11/2026 houve uma **correção** dentro da
`1.2` (seção 1.3): datas com horário passaram a ser recusadas, como o contrato
já dizia. A `1.3` (seção 1.4) acrescenta a **praça do pedágio**, obrigatória
nos pedágios novos: é incompatível, e back-end e front-end precisam ser
publicados juntos. A partir daqui,
qualquer mudança que afete o front-end (rota, método, campo, tipo, código de
resposta ou permissão) precisa ser comunicada e registrada neste documento
**antes** de ser publicada.

| Item | Valor |
|---|---|
| Base analisada | `main` em `fc644d3` + branch `release/producao` (1.0 e 1.1); `main` em `4571d2f` (1.2); branch `feat/pedagio-praca` sobre `331e111` (1.3) |
| Commit publicado | ver `docs/DEPLOYMENT_PRODUCTION.md`, seção "Registro de publicação" |
| Migrations | V1 a V13 (Flyway; V12 na `1.2`, V13 na `1.3`) |
| Política de cálculo | `rentabilidade-v1` (`CalculadoraRentabilidade.VERSAO_POLITICA`) |
| Referência normativa | [`docs/API.md`](API.md): regras de cada rota. Este documento é o resumo congelado |

## 1. O que mudou para o front-end neste release

**Na versão 1.0** (base `fc644d3`), nenhuma rota, DTO, tipo, código de
resposta ou permissão existente mudou em relação ao que o front-end já tinha
testado contra a API real. As versões seguintes mudaram contratos: `1.1`
(seção 1.1, aditiva), `1.2` (seção 1.2, **incompatível** no abastecimento e na
leitura do JSON) e a correção de datas (seção 1.3). Novidades da 1.0:

| Mudança | Efeito no front-end |
|---|---|
| **CORS** restrito à origem do front-end (`CORS_ORIGENS_PERMITIDAS`) | Em produção o Angular chama a API diretamente pela URL pública, sem proxy. Outra origem recebe `403` no preflight |
| `GET /actuator/health` público | Só para a hospedagem. Resposta `{"status":"UP"}` (ou `DOWN`) |
| Perfil `prod` | Nenhum efeito no contrato |

O `403` de CORS (origem não autorizada) é gerado pelo filtro de CORS do Spring
**antes** da API: corpo em texto simples, não no formato `{"status","erro","detalhes"}`.
O navegador não entrega essa resposta ao JavaScript de qualquer forma.

### 1.1 Mudanças da versão 1.1 (branch `fix/pendencias-producao`)

| Mudança | Tipo | Efeito no front-end |
|---|---|---|
| `429 Muitas tentativas` em `POST /api/auth/login`, `/api/auth/registro` e `/api/convites/ativacao`, com cabeçalho `Retry-After` (segundos), exposto no CORS | Aditiva | Mostrar `detalhes[0]` e não repetir a tentativa antes do `Retry-After`. O corpo segue `{status, erro, detalhes}` |
| Login: todas as falhas respondem o mesmo `401` `E-mail ou senha inválidos.` | Sem mudança | Já era a mensagem; agora também em tempo equivalente |
| Fluxo do convite, DTOs, JWT, perfis e datas | Sem mudança na `1.1` | — |

Limites e detalhes em `docs/CONFIGURACAO_SMTP.md`, seção 5.

### 1.2 Mudanças da versão 1.2 (branch `fix/lancamentos-quilometragem`)

| Mudança | Tipo | Efeito no front-end |
|---|---|---|
| `AbastecimentoRequest`: sai `hora`, entra `quilometragem` (inteiro, km do odômetro, de `0` a `9999999`). Vale para `POST`/`PUT` de `/abastecimentos` e para as listas `abastecimentos` da abertura (`POST /api/viagens`) e da viagem histórica | **Incompatível** | Enviar `quilometragem` como número inteiro (sem pontos, vírgula ou aspas). Sem ela, `400` "Informe a quilometragem do caminhão no abastecimento (odômetro, em km)." Decimal, texto ou fora da faixa: `400` |
| `hora` enviada no corpo | **`400`** | "Campo desconhecido: 'hora'." Nada é gravado. Sem exceção de compatibilidade: um cliente antigo já falharia pela falta da quilometragem |
| `AbastecimentoResponse`: entra `quilometragem` (inteiro ou `null`); `hora` continua, só leitura | Aditiva | Mostrar a quilometragem; `null` = abastecimento antigo, sem a informação ("não informada", nunca zero). `hora` só existe em registros antigos |
| Correção (`PUT`) de abastecimento antigo, gravado sem quilometragem | Regra | Pode continuar sem ela (não é inventada). Depois de informada, não pode ser apagada (`400`) |
| Auditoria de abastecimento corrigido | Campo | O campo `quilometragem` passa a aparecer em `alteracoes`; registros antigos podem ter `hora` |
| **Campo desconhecido** em qualquer corpo (`POST`/`PUT`, inclusive itens de listas) | **`400`** (antes era ignorado, ao contrário do que este documento dizia) | "Campo desconhecido: 'x'." Envie só os campos do contrato. Evita que um nome de campo errado seja descartado em silêncio |
| **Campos inteiros** (`ano`, `eixos`, `capacidadeTanqueLitros`, km da viagem, `quilometragem`, ids e `caminhaoIds`) | **`400`** para `1.5`, `"6"`, `""`, `true` | Antes `1.5` era truncado para `1` e `"6"` virava `6`. Envie número inteiro do JSON. "Campo 'x' com valor inválido." Nada é gravado |

A quilometragem não entra em nenhum cálculo financeiro (a política continua
`rentabilidade-v1`). Migration `V12__abastecimento_quilometragem.sql`: coluna
nula nos registros antigos; a coluna `hora` foi mantida com os dados antigos.

### 1.3 Correção de 26/11/2026: datas só `AAAA-MM-DD` (branch `chore/estabilizacao-windows-seguranca-smtp`)

| Mudança | Tipo | Efeito no front-end |
|---|---|---|
| Campos de data (`data`, `dataInicio`, `dataFim`… em qualquer corpo, inclusive listas) com horário: `"2026-11-21T14:30:00"`, `"2026-11-22T01:30:00.000Z"` | **`400`** (antes o horário era descartado em silêncio) | "Campo 'x' com valor inválido. Use o formato AAAA-MM-DD." Nada é gravado. Envie só a data local escolhida pelo usuário. **Não use `new Date().toISOString()`**: ele converte para UTC, e à noite no Brasil a data vira o dia seguinte. Antes da correção, esse dia seguinte era gravado (ou recusado como "data no futuro") |

Não muda rota, campo, tipo de resposta nem permissão: o contrato sempre foi
`AAAA-MM-DD` (seção 2); a API só deixou de aceitar o que estava fora dele.

### 1.4 Mudanças da versão 1.3 (branch `feat/pedagio-praca`)

| Mudança | Tipo | Efeito no front-end |
|---|---|---|
| `PedagioRequest`: entra `praca` (texto, até 120 caracteres). Vale para `POST`/`PUT` de `/pedagios` e para a lista `pedagios` da viagem histórica | **Incompatível** | Enviar `praca` em todo pedágio novo. Ausente, `null`, `""` ou só espaços: `400` "Informe o nome da praça de pedágio." Mais de 120 caracteres: `400` "praca: deve ter no máximo 120 caracteres". Os espaços das pontas são removidos |
| Front-end novo contra back-end antigo | **`400`** | "Campo desconhecido: 'praca'." (leitura estrita, `1.2`). Por isso as duas pontas sobem juntas |
| `PedagioResponse`: entra `praca` (texto ou `null`) | Aditiva | Mostrar a praça; `null` = pedágio antigo, sem a informação ("não informada", nunca inventar) |
| Correção (`PUT`) de pedágio antigo, gravado sem praça | Regra | Pode continuar sem ela. Depois de informada, não pode ser apagada (`400`). Texto em branco nunca é aceito |
| Auditoria de pedágio corrigido ou incluído em viagem cancelada | Campo | O campo `praca` passa a aparecer em `alteracoes` |
| Despesa extra | Sem mudança | Não tem `praca`; enviá-la no corpo dá `400` (campo desconhecido) |
| Quilometragem da viagem (`kmInicialVazio`, `kmInicialCarregado`, `kmFinalCarregado`) | Sem mudança | Já existia. Os momentos de envio estão em `docs/API.md` (seção Viagens) |

A praça não entra em nenhum cálculo financeiro (a política continua
`rentabilidade-v1`). Migration `V13__pedagio_praca.sql`: coluna nula nos
registros antigos, com `CHECK` de que só pedágio tem praça e de que ela não é
texto em branco.

## 2. Convenções

- **Base:** `https://<URL-DA-API>` (ainda a definir; ver o documento de deploy). Prefixo `/api`.
- **JSON UTF-8.** Datas `AAAA-MM-DD`, sem horário (com horário: `400`, seção 1.3); horas `HH:MM` ou `HH:MM:SS`; instantes
  (`...Em`) em ISO-8601 UTC; "hoje" segue `America/Sao_Paulo`.
- **Dinheiro e decimais:** número com até 2 casas (número ou texto numérico, `1500.00` ou `"1500.00"`).
- **Inteiros:** só número inteiro do JSON; decimal, texto, vazio ou booleano: `400`.
- **`PUT` substitui o recurso inteiro.** Não há `PATCH`.
- **Nulo em cálculo** = não calculável com os dados atuais, nunca zero.
- **Campo desconhecido no corpo:** `400` ("Campo desconhecido: 'x'."), desde a `1.2`; nada é gravado.

## 3. Autenticação (JWT)

- `Authorization: Bearer <token>`, obtido no registro, no login ou na ativação do convite.
- HS256, emissor `frota-mais`, validade de `JWT_HORAS` horas (padrão 8, de 1 a 24).
- Claims: `sub` (id do usuário), `empresaId`, `perfil`. **O front-end não deve
  autorizar nada pela claim:** o perfil válido é o devolvido no corpo
  (`perfil`), e o back-end confere tudo no banco a cada requisição.
- Sem refresh token, sem logout no servidor, sem `/api/me` e sem recuperação de senha.
  Logout = descartar o token. Token expirado ou usuário desativado: `401` → voltar ao login.

## 4. Erros

Corpo único: `{"status": 409, "erro": "Conflito de dados", "detalhes": ["..."]}`.
`detalhes` sempre em português; validação no formato `campo: mensagem`
(ex.: `abastecimentos[0].litros: é obrigatório`).

| Código | Quando |
|---|---|
| `400` | Validação, JSON malformado, enum/data inválidos, regra de dados |
| `401` | Sem token, token inválido ou expirado, usuário inativo, login recusado |
| `403` | Perfil sem permissão |
| `404` | Inexistente **ou de outra empresa**; motorista sem vínculo com o caminhão |
| `405` / `415` | Método ou `Content-Type` não suportados |
| `409` | Conflito com o estado atual |
| `429` | Limite de tentativas em login, registro ou ativação. Cabeçalho `Retry-After` (segundos) |
| `503` | E-mail não configurado no servidor (convites). Nada é gravado |
| `500` | Erro inesperado, com mensagem genérica |

## 5. Endpoints (41 + health)

Legenda: **P** = público, **A** = qualquer autenticado, **D** = só DONO,
**D/M** = DONO e MOTORISTA (o MOTORISTA só com caminhões vinculados; sem vínculo: `404`).

| Método e rota | Acesso | Sucesso |
|---|---|---|
| `POST /api/auth/registro` | P | `201` TokenResponse |
| `POST /api/auth/login` | P | `200` TokenResponse |
| `POST /api/auth/senha` | A | `204` |
| `POST /api/convites/ativacao` | P | `200` TokenResponse |
| `GET /api/caminhoes?incluirExcluidos=` | D/M | `200` lista |
| `GET /api/caminhoes/{id}` | D/M | `200` |
| `POST /api/caminhoes` | D | `201` |
| `PUT /api/caminhoes/{id}` | D | `200` |
| `DELETE /api/caminhoes/{id}` | D | `204` (exclusão lógica) |
| `GET /api/motoristas` | D | `200` lista |
| `GET /api/motoristas/{id}` | D | `200` |
| `POST /api/motoristas` | D | `201` (envia convite; sem SMTP: `503`) |
| `PUT /api/motoristas/{id}` | D | `200` |
| `PUT /api/motoristas/{id}/caminhoes` | D | `200` |
| `POST /api/motoristas/{id}/convite` | D | `200` (reenvio) |
| `DELETE /api/motoristas/{id}/convite` | D | `200` (cancelamento) |
| `GET /api/viagens?status=&caminhaoId=` | D/M | `200` lista de ViagemResumoResponse |
| `GET /api/viagens/{id}` | D/M | `200` ViagemResponse (`rentabilidade` nula para MOTORISTA) |
| `POST /api/viagens` | D/M | `201` |
| `PUT /api/viagens/{id}` | D/M (M só em andamento) | `200` |
| `POST /api/viagens/{id}/finalizar` | D/M | `200` |
| `POST /api/viagens/{id}/cancelar` | D | `200` |
| `POST /api/viagens/historicas` | D | `201` |
| `GET /api/viagens/{id}/alteracoes` | D | `200` |
| `GET /api/viagens/{id}/fotografias-anteriores` | D | `200` |
| `GET /api/viagens/indicadores` | D | `200` |
| `GET /api/viagens/indicadores/por-caminhao` | D | `200` |
| `POST /api/viagens/{viagemId}/abastecimentos` | D/M | `201` |
| `PUT /api/viagens/{viagemId}/abastecimentos/{id}` | D/M | `200` |
| `DELETE /api/viagens/{viagemId}/abastecimentos/{id}` | D/M | `204` (só em andamento) |
| `POST /api/viagens/{viagemId}/pedagios` | D/M | `201` |
| `PUT /api/viagens/{viagemId}/pedagios/{id}` | D/M | `200` |
| `DELETE /api/viagens/{viagemId}/pedagios/{id}` | D/M | `204` |
| `POST /api/viagens/{viagemId}/despesas-extras` | D/M | `201` |
| `PUT /api/viagens/{viagemId}/despesas-extras/{id}` | D/M | `200` |
| `DELETE /api/viagens/{viagemId}/despesas-extras/{id}` | D/M | `204` |
| `GET /api/manutencoes?caminhaoId=&de=&ate=&incluirExcluidas=` | D | `200` lista |
| `GET /api/manutencoes/{id}` | D | `200` |
| `POST /api/manutencoes` | D | `201` |
| `PUT /api/manutencoes/{id}` | D | `200` |
| `DELETE /api/manutencoes/{id}` | D | `204` (exclusão lógica) |
| `GET /actuator/health` (e `/liveness`, `/readiness`) | P | `200` `{"status":"UP"}` (só para a hospedagem) |

MOTORISTA nunca vê custo, lucro, margem, indicadores, auditoria nem
manutenções; não altera viagem encerrada, não cria histórica e não cancela.
Indicadores aceitam um filtro de período: `ano`; `ano`+`mes`; `semana`
(qualquer data da semana); ou `de`/`ate`. Também aceitam `caminhaoId` opcional.

## 6. DTOs

`*` = obrigatório (validação do back-end; algumas regras adicionais, como
`status` no `PUT` de caminhão, ficam nos serviços e estão em `docs/API.md`).

**Requisições**

| DTO | Campos |
|---|---|
| RegistroRequest | `nomeEmpresa*`, `nome*`, `email*`, `senha*` |
| LoginRequest | `email*`, `senha*` |
| TrocaSenhaRequest | `senhaAtual*`, `novaSenha*` |
| AtivacaoRequest | `token*`, `senha*` |
| CaminhaoRequest | `placa*`, `marca*`, `modelo*`, `ano*`, `eixos*` (1 a 20), `status` (obrigatório no `PUT`), `capacidadeTanqueLitros` |
| MotoristaRequest | `nome*`, `email*`, `caminhaoIds` |
| MotoristaAtualizacaoRequest | `nome*`, `ativo*` |
| VinculosRequest | `caminhaoIds*` (lista completa) |
| ViagemCriacaoRequest | `caminhaoId*`, `motoristaId`, `dataInicio*`, `origem`, `destino`, `valorFrete`, `kmInicialVazio`, `kmInicialCarregado`, `consumoMedioVazio`, `consumoMedioCarregado`, `abastecimentos` (até 200) |
| ViagemAtualizacaoRequest | `dataInicio*`, `origem`, `destino`, `valorFrete`, `kmInicialVazio`, `kmInicialCarregado`, `consumoMedioVazio`, `consumoMedioCarregado`, `dataFim`, `kmFinalCarregado`, `motoristaId` |
| FinalizacaoRequest | `dataFim*`, `kmFinalCarregado*`, `consumoMedioVazio`, `consumoMedioCarregado` |
| CancelamentoRequest | `motivo*`, `dataFim`, `kmFinalCarregado`, `consumoMedioVazio`, `consumoMedioCarregado` |
| ViagemHistoricaRequest | `caminhaoId*`, `motoristaId`, `dataInicio*`, `dataFim*`, `origem*`, `destino*`, `valorFrete*`, `kmInicialVazio`, `kmInicialCarregado*`, `kmFinalCarregado*`, `consumoMedioVazio`, `consumoMedioCarregado*`, `abastecimentos`, `pedagios`, `despesasExtras` (até 200 cada) |
| AbastecimentoRequest | `tipo*`, `data*`, `quilometragem*` (inteiro; só a correção de um registro antigo pode omitir), `litros*`, `valorTotal*` |
| PedagioRequest | `praca*` (até 120; só a correção de um registro antigo pode omitir), `data*`, `valor*` |
| DespesaExtraRequest | `descricao*` (livre), `data*`, `valor*` |
| ManutencaoRequest | `caminhaoId*`, `data*`, `descricao*`, `valor*` |

**Respostas**

| DTO | Campos |
|---|---|
| TokenResponse | `token`, `nome`, `perfil` |
| CaminhaoResponse | `id`, `placa`, `marca`, `modelo`, `ano`, `eixos`, `status`, `capacidadeTanqueLitros`, `inativadoEm`, `excluidoEm` |
| MotoristaResponse | `id`, `nome`, `email`, `situacao`, `caminhaoIds`, `conviteExpiraEm` |
| ViagemResumoResponse | `id`, `caminhaoId`, `placa`, `motoristaId`, `motoristaNome`, `status`, `origem`, `destino`, `dataInicio`, `dataFim`, `valorFrete`, `kmVazio`, `kmCarregado`, `custoOperacionalTotal`, `lucro`, `margemPercentual`, `calculoCompleto` |
| ViagemResponse | `id`, `caminhaoId`, `placa`, `motoristaId`, `motoristaNome`, `status`, `origem`, `destino`, `dataInicio`, `dataFim`, `valorFrete`, `kmInicialVazio`, `kmFinalVazio`, `kmInicialCarregado`, `kmFinalCarregado`, `consumoMedioVazio`, `consumoMedioCarregado`, `criadaEm`, `atualizadaEm`, `finalizadaEm`, `cadastroRetroativoEm`, `canceladaEm`, `motivoCancelamento`, `abastecimentosDiesel[]`, `abastecimentosArla[]`, `pedagios[]`, `despesasExtras[]`, `rentabilidade` |
| RentabilidadeResponse | `receita`, `kmVazio`, `kmCarregado`, `litrosEstimadosVazio`, `litrosEstimadosCarregado`, `precoMedioDiesel`, `origemPrecoDiesel`, `viagemReferenciaPrecoDieselId`, `referenciaPrecoConsolidadaEm`, `custoDieselVazio`, `custoDieselCarregado`, `custoArla`, `pedagios`, `despesasExtras`, `custoOperacionalTotal`, `lucro`, `margemPercentual`, `calculoCompleto`, `pendencias[]`, `politicaCalculo`, `resultadoConsolidadoEm` |
| AbastecimentoResponse | `id`, `tipo`, `data`, `quilometragem` (`null` em registros antigos), `hora` (legado, só registros antigos), `litros`, `valorTotal` |
| PedagioResponse | `id`, `praca` (`null` em registros antigos), `data`, `valor` |
| DespesaExtraResponse | `id`, `descricao`, `data`, `valor` |
| AlteracaoViagemResponse | `id`, `alteradaEm`, `usuarioId`, `usuarioNome`, `perfil`, `entidade`, `registroId`, `campo`, `valorAnterior`, `valorNovo` |
| FotografiaAnteriorResponse | `id`, `substituidaEm`, `substituidaPorId`, `substituidaPorNome`, `perfil`, `resultado`, `resultadoNovo` |
| IndicadoresResponse | `de`, `ate`, `caminhaoId`, `criterioPeriodo`, `viagensFinalizadas`, `viagensConsideradas`, `viagensIncompletas`, `viagensComCalculoIncompleto[]`, `valorFreteIncompletasNaoIncluido`, `receitaTotal`, `custoDieselVazio`, `custoDieselCarregado`, `custoArla`, `pedagios`, `despesasExtras`, `custoOperacionalTotal`, `lucroTotal`, `margemPercentual`, `kmVazio`, `kmCarregado`, `custoPorKm`, `lucroPorKm`, `percentualKmVazio`, `consumoMedioKmPorLitro`, `dieselPago`, `dieselEstimado`, `diferencaDieselPagoEstimado`, `quantidadeManutencoes`, `custoManutencoes`, `resultadoAposManutencoes`, `viagensCanceladas`, `canceladasComCustoIncompleto[]`, `receitaCanceladas`, `custoCanceladas`, `resultadoCanceladas`, `resultadoFinanceiroPeriodo` |
| IndicadoresCaminhaoResponse | `caminhaoId`, `placa`, `indicadores` |
| ManutencaoResponse | `id`, `caminhaoId`, `placa`, `data`, `descricao`, `valor`, `criadaEm`, `atualizadaEm`, `excluidaEm` |

**Enums:** `StatusCaminhao` ATIVO, INATIVO, EXCLUIDO · `StatusViagem`
EM_ANDAMENTO, FINALIZADA, CANCELADA · `TipoCombustivel` DIESEL, ARLA ·
`SituacaoMotorista` CONVITE_PENDENTE, ATIVO, INATIVO · `Perfil` DONO,
MOTORISTA · `OrigemPrecoDiesel` ABASTECIMENTOS_DA_VIAGEM,
ULTIMO_PRECO_DO_CAMINHAO, SEM_REFERENCIA · `entidade` (auditoria) VIAGEM,
ABASTECIMENTO, PEDAGIO, DESPESA_EXTRA.

## 7. Configuração que o front-end precisa

| O quê | Valor |
|---|---|
| URL base da API (homologação) | `https://p01--frotamais-api-hml--hn7fxvh6c8pw.code.run`, sem barra final. Na Vercel: `FROTA_API_URL` com esse valor e novo build (**pendente**). Produção real: a definir |
| Origem do front-end | Informar ao back-end a origem https **exata** (ex.: `https://app.exemplo.com`, sem barra final), que vai em `CORS_ORIGENS_PERMITIDAS` |
| Tela de ativação do convite | Informar a URL (a rota do front é `/ativar-conta`; ex.: `https://app.exemplo.com/ativar-conta`). O back-end envia `?token=...` nela, e a tela faz `POST /api/convites/ativacao` |
| Cabeçalhos | `Authorization: Bearer ...` e `Content-Type: application/json`. Sem cookies (`withCredentials` desligado) |
| Proxy do Angular | Só em desenvolvimento. Em produção, URL absoluta da API |

## 8. Dependências externas

| Dependência | Situação |
|---|---|
| PostgreSQL | Homologação: Neon (PostgreSQL 18.7). Produção real: **pendente** |
| SMTP | Homologação: Brevo, com convite real entregue em 28/11/2026. Sem SMTP, cadastro e reenvio de convite respondem `503`. Guia: `docs/CONFIGURACAO_SMTP.md` |
| Hospedagem com HTTPS | Homologação: Northflank (`docs/DEPLOY_NORTHFLANK.md`). Produção real: **pendente** |
