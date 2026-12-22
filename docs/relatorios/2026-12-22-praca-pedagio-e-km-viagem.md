# Relatório técnico: praça do pedágio e marcos de quilometragem da viagem

| Item | Valor |
|---|---|
| Data | 22/12/2026 |
| Branch | `feat/pedagio-praca`, criada a partir da `main` em `331e111` (limpa e atualizada com `origin/main`) |
| Contrato HTTP | `1.2` → **`1.3`** (`docs/RELEASE_HANDOFF.md`, seção 1.4) |
| Migration | `V13__pedagio_praca.sql` |
| Política de cálculo | `rentabilidade-v1`, **sem alteração** |
| Estado | Implementado e testado localmente. **Sem commit, push ou deploy** (aguardam autorização) |

## A. Resumo executivo

| Mudança | Problema resolvido |
|---|---|
| **Praça do pedágio** (`praca`), obrigatória em todo pedágio novo | O transportador sabia quanto gastou em pedágio, mas não onde. A praça passa a ficar gravada no próprio lançamento, como texto histórico: renomear ou deixar de usar uma praça no futuro não altera o que foi registrado |
| **Marcos de quilometragem da viagem**: nenhuma mudança de código; testes e documentação novos | Os três marcos pedidos (início, carregamento e fim) **já existiam** desde a decisão P4 (Anexo A do contexto), com as validações pedidas. Faltava fixar o fluxo de ponta a ponta em testes e documentar para o front-end *quando* cada um é enviado |

O proprietário decidiu em 22/12/2026, antes da implementação:

1. a praça passa a ser **obrigatória imediatamente**, com **publicação conjunta** de back-end e front-end;
2. o modelo de quilometragem continua o mesmo: frete sem deslocamento vazio começa no carregamento;
3. o carregamento continua sendo registrado pelo `PUT` da viagem em andamento, **sem endpoint novo**.

## B. Diagnóstico da implementação anterior

### Pedágios

- Não há tabela própria. O pedágio é uma linha de `despesas_viagem` com `tipo = 'PEDAGIO'` (a despesa extra usa `tipo = 'EXTRA'` e `descricao`).
- Campos: `data` e `valor` (valor efetivamente pago, sem eixos nem tag, decisão P6).
- Rotas: `POST/PUT/DELETE /api/viagens/{viagemId}/pedagios[/{id}]` (`LancamentoController` → `LancamentoService`), mais a lista `pedagios` da viagem histórica (`ViagemService.criarHistorica`).
- Na consulta, os pedágios aparecem só dentro do detalhe da viagem (`ViagemResponse.pedagios[]`). Não existe uma listagem própria de pedágios.
- O isolamento vem da viagem: `viagemParaIncluir`/`viagemParaLancar` localizam a viagem por empresa e conferem o vínculo do MOTORISTA. Viagem encerrada segue as regras de finalizada e cancelada, e correções são auditadas por `AuditoriaViagem`.

### Viagens: quilometragem

| Marco pedido | Campo existente | Onde é recebido | Validações já existentes |
|---|---|---|---|
| KM inicial | `kmInicialVazio` | `POST /api/viagens` (abertura); `PUT` em andamento | `0` a `9999999` (`@PositiveOrZero @Max`). Opcional: sem deslocamento vazio, a viagem começa no carregamento |
| KM no carregamento | `kmInicialCarregado` | Abertura ou `PUT /api/viagens/{id}` em andamento | Tem de ser **maior** que `kmInicialVazio`. A abertura exige um dos dois |
| KM final | `kmFinalCarregado` | `POST /api/viagens/{id}/finalizar` (obrigatório); cancelamento (opcional); `PUT` só em viagem encerrada (correção do DONO) | Tem de ser **maior** que o carregamento. Exige carregamento informado. `PUT` de viagem em andamento com km final dá `400` |

As colunas `viagens.km_inicial_vazio`, `km_inicial_carregado` e `km_final_carregado` (V1) são nulas. A resposta devolve `null` quando o marco não foi registrado. `kmFinalVazio` é derivado (= carregamento quando há saída vazia). A correção do DONO em viagem encerrada é auditada campo a campo. O MOTORISTA não altera viagem encerrada (`403`).

**Divergências entre o pedido e o código, mantidas por decisão:**

- **"Não inferior" × "maior":** o pedido aceita carregamento igual ao inicial e final igual ao carregamento. O código exige estritamente maior. Foi mantido porque km igual significa percurso de 0 km: no vazio, é o frete sem vazio, representado por `kmInicialVazio = null`; no carregado, a viagem não andou. É a regra confirmada e testada desde antes.
- **KM inicial sempre obrigatório:** o pedido trata o KM inicial como um marco próprio. No modelo P4, ele só existe quando há deslocamento vazio. O proprietário confirmou o modelo atual. Nada é associado automaticamente: sem vazio, `kmInicialVazio` fica `null`, nunca recebe o valor do carregamento.

## C. Alterações realizadas

### Código de produção (`src/main/java/br/com/frotamais/viagem/`)

| Arquivo | Alteração |
|---|---|
| `Despesa.java` | Campo `praca` (`@Column(length = 120)`), getter e setter |
| `PedagioRequest.java` | Componente `praca` (`@Size(max = 120)`). A obrigatoriedade fica no serviço, porque depende de o registro ser antigo |
| `PedagioResponse.java` | Componente `praca` (`null` nos pedágios antigos) |
| `RegrasLancamento.java` | `validarPedagio(req, pracaObrigatoria)`: aplica `trim`, recusa vazio ou só espaços e exige a praça quando obrigatória. Devolve o valor a gravar. Mensagem `PRACA_OBRIGATORIA` |
| `LancamentoService.java` | `adicionarPedagio`: praça obrigatória. `atualizarPedagio`: obrigatória se o registro já tem praça (o antigo pode continuar sem). A validação acontece antes de alterar a entidade |
| `ViagemService.java` | `criarHistorica`: valida a praça de cada pedágio junto com as demais validações (antes de gravar qualquer coisa) e grava o valor normalizado |
| `AuditoriaViagem.java` | `campos(Despesa)` inclui `praca` para pedágio. Correções e inclusões em viagem cancelada passam a auditá-la |

Não mudaram: controllers, `@PreAuthorize`, repositórios, `seguranca/` (inclusive `GuardaProducao` e a estratégia do Flyway), `CalculadoraRentabilidade`, `PoliticaCalculo`, configurações e as entidades e DTOs de viagem e abastecimento.

### Banco

`src/main/resources/db/migration/V13__pedagio_praca.sql` (seção F).

### Testes

- Novos: `PracaPedagioTest` (13) e `MarcosQuilometragemViagemTest` (11). Detalhes na seção G.
- Ajustados em 18 arquivos de teste existentes: os corpos de pedágio passaram a enviar `"praca": "Praça Teste"`, inclusive o helper `ApiViagemTeste.pedagio(...)`. Nenhum status esperado mudou. Sem isso, os testes de isolamento, permissão e período passariam pelo motivo errado (praça ausente) ou falhariam antes da regra que pretendem testar.
- Uma expectativa foi alterada: `QuilometragemAbastecimentoTest.pedagioEDespesaExtraSaoGravadosEConsultados` conferia o formato exato da resposta (`[id, data, valor]`) e agora espera `[id, praca, data, valor]`. A falha era consequência direta e intencional do contrato 1.3.

### Documentação

| Arquivo | Alteração |
|---|---|
| `docs/API.md` | Regras de `praca` na tabela de lançamentos; tabela dos três marcos de KM com o momento de envio de cada um; lista `pedagios` da histórica |
| `docs/RELEASE_HANDOFF.md` | Versão 1.3, seção 1.4 (mudanças para o front-end), DTOs `PedagioRequest`/`PedagioResponse`, migrations V1 a V13 |
| `docs/MIGRATIONS.md` | Linha da V13 |
| `docs/CONTEXTO_FROTA_MAIS.md` | Seção 0.7 com as decisões de 22/12/2026 |
| `docs/frotamais-api.http` | Exemplos de pedágio com `praca`. Corrigido também um exemplo antigo de viagem histórica sem `quilometragem` no abastecimento, que daria `400` desde a 1.2 |
| `CLAUDE.md` | Referência à seção 0.7 e à versão do contrato |
| `docs/relatorios/` | Este relatório e o prompt do front-end |

O projeto não usa OpenAPI/Swagger: não há dependência `springdoc` no `pom.xml`. A referência do contrato é `docs/API.md` mais `docs/RELEASE_HANDOFF.md`.

## D. Contrato atualizado da API

Convenções que valem para tudo abaixo: `Authorization: Bearer <token>` obrigatório; JSON UTF-8; datas `AAAA-MM-DD` sem horário; inteiros só como número inteiro do JSON; **campo desconhecido no corpo → `400`**; `PUT` substitui o recurso inteiro. Erros sempre no formato `{"status", "erro", "detalhes": [...]}`.

Perfis: **DONO** e **MOTORISTA**. O MOTORISTA só acessa viagens de caminhões vinculados a ele; sem vínculo ou de outra empresa, a resposta é `404`.

### D.1 `POST /api/viagens/{viagemId}/pedagios`: lançar pedágio

- **Perfis:** DONO e MOTORISTA (vinculado). Em viagem **cancelada**, só o DONO (inclusão auditada).
- **Campos:**

| Campo | Tipo | Obrigatório | Regra |
|---|---|---|---|
| `praca` | texto | **sim** | Até 120 caracteres; espaços das pontas removidos; vazio ou só espaços → `400` |
| `data` | `AAAA-MM-DD` | sim | Dentro do período da viagem; não no futuro |
| `valor` | número, 2 casas | sim | `> 0` |

Requisição:

```json
{ "praca": "Palmital", "data": "2026-12-22", "valor": 18.90 }
```

Resposta `201`:

```json
{ "id": 731, "praca": "Palmital", "data": "2026-12-22", "valor": 18.90 }
```

| Código | Quando (`detalhes[0]`) |
|---|---|
| `400` | Praça ausente, `null`, vazia ou só espaços: `Informe o nome da praça de pedágio.` |
| `400` | Mais de 120 caracteres: `praca: deve ter no máximo 120 caracteres` |
| `400` | Data fora do período ou no futuro; valor ausente, zero, negativo ou com mais de 2 casas; campo desconhecido; data com horário |
| `401` | Sem token, token inválido ou expirado, usuário inativo |
| `403` | MOTORISTA em viagem cancelada |
| `404` | Viagem inexistente, de outra empresa ou de caminhão não vinculado ao MOTORISTA |
| `409` | Viagem finalizada (não aceita lançamento novo) |

### D.2 `PUT /api/viagens/{viagemId}/pedagios/{id}`: corrigir pedágio

- **Perfis:** DONO e MOTORISTA com a viagem em andamento. Em viagem encerrada, só o DONO, com correção auditada e fotografia financeira regravada (só desta viagem). O MOTORISTA recebe `403`.
- **Campos:** os mesmos do `POST`. O `PUT` substitui tudo: **envie a praça de novo**.
- **Pedágio antigo (gravado sem praça):** pode omitir `praca` ou enviar `null` (continua `null`). Pode também informá-la. Texto em branco nunca é aceito.
- **Pedágio com praça:** a praça é obrigatória (não pode ser apagada).

```json
{ "praca": "Ourinhos", "data": "2026-12-22", "valor": 21.40 }
```

Resposta `200`: mesmo formato do `POST`. Erros: os do `POST` (exceto o `409` de finalizada, porque o DONO corrige viagem finalizada), mais `404` para pedágio inexistente na viagem.

### D.3 `DELETE /api/viagens/{viagemId}/pedagios/{id}`

Sem mudança: `204`, só com a viagem em andamento (`409` em encerrada).

### D.4 Leitura dos pedágios

Os pedágios são lidos dentro do detalhe da viagem: `GET /api/viagens/{id}` (DONO e MOTORISTA vinculado), em `pedagios[]`.

```json
"pedagios": [
  { "id": 731, "praca": "Palmital", "data": "2026-12-22", "valor": 18.90 },
  { "id": 412, "praca": null,       "data": "2026-11-10", "valor": 12.40 }
]
```

`praca: null` indica um pedágio lançado antes da 1.3. Não há listagem separada de pedágios; a listagem `GET /api/viagens` não traz lançamentos (sem mudança).

### D.5 `POST /api/viagens/historicas` (só DONO)

Cada item de `pedagios` segue o `PedagioRequest` acima, com **`praca` obrigatória**. Um item sem praça recusa a operação inteira (`400`) e nada é gravado. Na lista, o erro de tamanho aparece como `pedagios[0].praca: deve ter no máximo 120 caracteres`.

```json
{
  "caminhaoId": 12, "dataInicio": "2026-10-01", "dataFim": "2026-10-03",
  "origem": "Santos/SP", "destino": "Goiânia/GO", "valorFrete": 9000.00,
  "kmInicialCarregado": 110000, "kmFinalCarregado": 110900, "consumoMedioCarregado": 2.40,
  "abastecimentos": [ { "tipo": "DIESEL", "data": "2026-10-01", "quilometragem": 110000, "litros": 380, "valorTotal": 2280.00 } ],
  "pedagios": [ { "praca": "Palmital", "data": "2026-10-02", "valor": 310.50 } ],
  "despesasExtras": [ { "descricao": "Alimentação", "data": "2026-10-02", "valor": 85.00 } ]
}
```

### D.6 Auditoria: `GET /api/viagens/{id}/alteracoes` (só DONO)

Sem mudança de formato. Para `entidade = "PEDAGIO"`, pode aparecer `campo = "praca"`:

```json
{ "entidade": "PEDAGIO", "registroId": 731, "campo": "praca",
  "valorAnterior": "Palmital", "valorNovo": "Ourinhos", "perfil": "DONO", "...": "..." }
```

### D.7 Quilometragem da viagem: quando o front envia cada marco

Nenhuma rota ou campo mudou. Inteiros de `0` a `9999999`.

| Momento na tela | Rota | Campo | Obrigatório? |
|---|---|---|---|
| **1. Início da viagem** ("+ Nova Viagem") | `POST /api/viagens` | `kmInicialVazio` (se o caminhão sai vazio para buscar a carga) e/ou `kmInicialCarregado` (se já sai carregado) | Pelo menos um dos dois |
| **2. Carregamento** (viagem em andamento) | `PUT /api/viagens/{id}` (corpo completo: `dataInicio` e os demais dados atuais) | `kmInicialCarregado` | Antes de finalizar |
| **3. Fim da viagem** (descarga) | `POST /api/viagens/{id}/finalizar` | `kmFinalCarregado` | **Sim** |
| Cancelamento (só DONO) | `POST /api/viagens/{id}/cancelar` | `kmFinalCarregado` | Não; se vier, é validado |
| Correção de viagem encerrada (só DONO) | `PUT /api/viagens/{id}` | os três | Finalizada continua completa |

**Abertura** (`201` → `ViagemResponse`):

```json
{ "caminhaoId": 12, "dataInicio": "2026-12-22", "origem": "Campinas/SP", "destino": "Santos/SP",
  "valorFrete": 5000.00, "kmInicialVazio": 150000, "consumoMedioVazio": 3.00 }
```

**Carregamento** (`200` → `ViagemResponse`). O `PUT` substitui: campo omitido é apagado.

```json
{ "dataInicio": "2026-12-22", "origem": "Campinas/SP", "destino": "Santos/SP", "valorFrete": 5000.00,
  "kmInicialVazio": 150000, "kmInicialCarregado": 150120, "consumoMedioVazio": 3.00, "motoristaId": 45 }
```

O DONO precisa reenviar `motoristaId` (ausente = sem motorista). O MOTORISTA não troca o responsável: ele omite o campo ou envia o próprio id.

**Finalização** (`200` → `ViagemResponse`, `status: "FINALIZADA"`):

```json
{ "dataFim": "2026-12-23", "kmFinalCarregado": 150620, "consumoMedioCarregado": 2.50 }
```

**Resposta (trecho do `ViagemResponse`):**

```json
{ "kmInicialVazio": 150000, "kmFinalVazio": 150120, "kmInicialCarregado": 150120, "kmFinalCarregado": 150620,
  "rentabilidade": { "kmVazio": 120, "kmCarregado": 500, "...": "..." } }
```

| Código | Quando (`detalhes[0]`) |
|---|---|
| `400` | Negativo ou acima de `9999999`; decimal ou texto |
| `400` | `Informe a quilometragem inicial: do deslocamento vazio ou do carregamento.` |
| `400` | `A quilometragem do carregamento deve ser maior que a da saída do deslocamento vazio.` |
| `400` | `A quilometragem final deve ser maior que a do carregamento.` |
| `400` | `Informe a quilometragem do carregamento antes da quilometragem final.` |
| `400` | `Data final e quilometragem final são informadas na finalização da viagem.` (`PUT` em andamento) |
| `400` | Finalização sem `kmFinalCarregado` (`kmFinalCarregado: é obrigatório`) ou com dados faltando (`Para finalizar a viagem, informe: ...`) |
| `403` | MOTORISTA alterando viagem encerrada; MOTORISTA cancelando |
| `404` | Viagem de outra empresa ou de caminhão não vinculado ao MOTORISTA |
| `409` | Finalizar viagem já finalizada ou cancelada; sobreposição de períodos |

## E. Regras de negócio

**Praça do pedágio**

1. Todo pedágio novo (lançamento ou viagem histórica) exige a praça, um texto livre de até 120 caracteres.
2. Os espaços das pontas são removidos; os internos são mantidos. Texto vazio ou só com espaços é recusado.
3. A praça é gravada no lançamento como informação histórica. Não há cadastro de praças nem referência dinâmica.
4. Pedágios antigos ficam com praça desconhecida (`null`). Nada é inventado ou preenchido retroativamente. A correção pode mantê-la desconhecida ou informá-la; depois de informada, ela não volta a ser desconhecida.
5. A praça não entra em nenhum cálculo: custos, lucro, indicadores e fotografias usam só o valor, como antes.
6. Permissões, períodos e estados não mudaram: valem as regras de lançamento de pedágio (finalizada não aceita novo; cancelada aceita só do DONO; exclusão só em andamento).
7. Despesa extra não tem praça (enviar `praca` nela dá `400`).

**Quilometragem da viagem:** valem as regras de sempre (seção B), sem alteração. O km dos abastecimentos é outra informação e não altera os marcos da viagem (testado).

## F. Banco de dados

`V13__pedagio_praca.sql`:

```sql
ALTER TABLE despesas_viagem ADD COLUMN praca VARCHAR(120);
ALTER TABLE despesas_viagem ADD CONSTRAINT ck_despesas_viagem_praca
    CHECK (praca IS NULL OR (tipo = 'PEDAGIO' AND btrim(praca) <> ''));
```

| Item | Decisão |
|---|---|
| Tipo | `VARCHAR(120)`, mesmo tamanho de `origem` e `destino` da viagem |
| Nulabilidade | Nula: os registros antigos não têm a informação. A obrigatoriedade dos novos fica na aplicação, como na V12 |
| Integridade | `CHECK`: só pedágio tem praça, e ela nunca é texto em branco. Linhas antigas (`NULL`) satisfazem o `CHECK`, então a migration não falha em banco com dados |
| Registros antigos | Preservados, sem `UPDATE` de preenchimento |
| Índices e relacionamentos | Nenhum índice novo (não há consulta por praça). FKs inalteradas |
| Operação | `ADD COLUMN` nulo sem default é só metadado no PostgreSQL (não reescreve a tabela). O `CHECK` valida as linhas existentes uma vez |

**Ensaio sobre dados existentes** (banco descartável novo `frotamais_ensaio_v13`, script em scratchpad): V1 a V12 aplicadas do zero; inseridos 2 pedágios e 1 despesa extra no formato antigo; V13 aplicada. Resultado: 3 linhas preservadas, todas com `praca` nula; o banco recusou praça em branco, praça em despesa extra e praça com 121 caracteres, e aceitou `Palmital` num pedágio antigo. No `frotamais_test_flyway`, a V13 foi aplicada de forma incremental sobre um schema que já estava na V12 (`flyway_schema_history`: V12 em 26/11/2026, V13 em 22/12/2026).

## G. Testes

Todos executados no Windows (Temurin 21.0.13.1, PostgreSQL 16 local), contra `frotamais_test_flyway`.

| Execução | Comando | Resultado |
|---|---|---|
| Referência, antes de alterar | `.\mvnw.cmd clean verify` | 348 testes, 0 falhas, 0 erros, 0 ignorados |
| Classes novas | `.\mvnw.cmd test "-Dtest=PracaPedagioTest,MarcosQuilometragemViagemTest"` | 13 + 11, 0 falhas |
| Mutação (praça opcional no `POST`) | mesma classe, código alterado e restaurado em seguida | 1 falha esperada (`pedagioNovoSemPracaERecusadoENadaEGravado`): o teste detecta a regra removida |
| Suíte completa, 1ª | `.\mvnw.cmd clean verify` | 372 testes, **1 falha**: `QuilometragemAbastecimentoTest.pedagioEDespesaExtraSaoGravadosEConsultados` (formato exato da resposta; ver seção C) |
| Suíte completa, final | `.\mvnw.cmd clean verify` | **372 testes em 51 classes, 0 falhas, 0 erros, 0 ignorados**; build gerado (exit 0) |

Avisos de `GuardaProducao` e do Flyway no log vêm dos testes que provocam essas recusas de propósito (`GuardaProducaoTest`), como na execução de referência.

**`PracaPedagioTest` (13):** grava sem espaços das pontas e devolve no lançamento e no detalhe (conferido no banco); recusa ausente, `null`, `""` e só espaços sem gravar; limite de 120 (121 → `400` com a mensagem do campo; 120 aceito); correção troca mas não apaga; pedágio antigo consultável com `null` e entrando no custo; correção do antigo mantém desconhecida ou informa e depois não apaga; viagem histórica exige praça em cada item e não grava nada se faltar; auditoria na correção de finalizada; auditoria na inclusão em cancelada; MOTORISTA vinculado lança e lê, outra empresa recebe `404` sem alterar nada; despesa extra sem praça (e `praca` no corpo dela → `400`); banco recusa praça em branco; banco recusa praça em despesa extra.

**`MarcosQuilometragemViagemTest` (11):** cada marco no seu momento, pelo MOTORISTA vinculado (conferido no banco, no detalhe e na listagem); frete sem vazio começa no carregamento; negativo recusado nos três momentos; carregamento ≤ saída e final ≤ carregamento recusados sem alterar a viagem; não finaliza sem km final nem sem carregamento; km final não entra pelo `PUT` em andamento; viagens antigas sem os marcos consultáveis (finalizada mantém a fotografia); MOTORISTA não corrige finalizada (`403`), DONO corrige com validação, nova fotografia e auditoria; outra empresa e motorista sem vínculo recebem `404`; cancelamento não exige km final mas valida se informado; km do abastecimento não altera os marcos.

**Regressão:** os testes de abastecimento, despesas, cancelamento, finalização, histórica, indicadores, fotografia, isolamento, permissões e concorrência continuam passando com os corpos atualizados.

**Não executado:** a API não foi iniciada contra o `frotamais_dev_local` (isso aplicaria a V13 num banco persistente, o que exige autorização); nenhum teste de front-end; nenhum ambiente publicado foi tocado.

## H. Segurança e compatibilidade

- **Multiempresa:** nenhuma consulta nova. Pedágios continuam alcançados só pela viagem localizada por `empresaId` do token, com o vínculo do MOTORISTA conferido. Os testes usam tokens reais: outra empresa recebe `404` e nada muda no banco.
- **Permissões:** nenhum `@PreAuthorize`, controller ou regra de perfil foi alterado.
- **DTOs:** `PedagioRequest` só ganhou `praca`. Não há campo de empresa, viagem, tipo ou autor no corpo, e a leitura estrita recusa campos desconhecidos.
- **Estados:** finalizada não aceita pedágio novo; cancelada só do DONO (auditado); exclusão só em andamento. A validação da praça roda depois das checagens de acesso e estado e antes de qualquer alteração.
- **Histórico:** nada é apagado ou reescrito; registros antigos continuam legíveis; a fotografia financeira de fretes encerrados não é recalculada, exceto na correção explícita daquele frete (regra existente).
- **Financeiro:** `CalculadoraRentabilidade`, `VERSAO_POLITICA` e indicadores intactos.
- **Produção:** `GuardaProducao`, a estratégia de migração do Flyway e as configurações de perfil não foram tocadas. Nenhum segredo foi lido ou escrito; o diff não contém credenciais nem conteúdo de `contexto-local/`.
- **Compatibilidade:** mudança **incompatível** para clientes que lançam pedágio (seção I).

## I. Pendências e decisões

1. **Publicação conjunta obrigatória.** Back-end 1.3 com front-end antigo: todo lançamento de pedágio dá `400` (praça ausente). Front-end novo com back-end 1.2: `400` (campo desconhecido `praca`). Publique os dois na mesma janela, sem lançamentos de pedágio durante a troca. Os documentos registram só a homologação publicada (Northflank + Neon); se já houver clientes usando, combine a janela com eles.
2. **Antes de publicar:** Flyway aplica a V13 na subida (fazer backup ou branch do Neon antes); conferir `flyway_schema_history`; build manual com o SHA conferido (CI desligado na Northflank); tudo isso só com autorização.
3. **Decisões tomadas por mim (pequenas, seguindo o padrão do repositório):** nome do campo `praca`; tamanho 120; `trim` só nas pontas (como `origem`, `destino` e a descrição da despesa extra); obrigatoriedade no serviço, e não com `@NotBlank`, para permitir a correção de registros antigos (mesmo padrão da quilometragem do abastecimento, V12); `CHECK` no banco também para despesas extras.
4. **Não feito, fora do escopo:** cadastro, sugestão ou autocompletar de praças; busca ou indicadores por praça; listagem própria de pedágios.
5. **Banco de ensaio:** `frotamais_ensaio_v13` ficou criado no PostgreSQL local. Para removê-lo (operação destrutiva, só se quiser): `psql -h localhost -U postgres -d postgres -c "DROP DATABASE frotamais_ensaio_v13"`.
6. **Observação existente, não corrigida:** `ViagemService` tem um import não usado (`java.util.stream.Stream`), anterior a esta tarefa.

## J. Instruções de execução

PowerShell, na raiz do repositório:

```powershell
# Java 21 na sessão (se java -version mostrar 17)
$env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME','Machine').TrimEnd('\'); $env:Path = "$env:JAVA_HOME\bin;$env:Path"

# Suíte completa (usa só o frotamais_test_flyway; o Flyway aplica a V13 nele)
.\mvnw.cmd clean verify

# Só os testes desta evolução
.\mvnw.cmd test "-Dtest=PracaPedagioTest,MarcosQuilometragemViagemTest"

# API local na 8080 (aplica a V13 no frotamais_dev_local na subida: faça isso só se concordar em migrar esse banco)
.\run-dev-frotamais.ps1
```

Validação manual com a API local: use os exemplos de `docs/frotamais-api.http` ("Pedágio", "Corrigir pedágio" e "Viagem histórica"). Confira a migration com:

```powershell
psql -h localhost -U postgres -d frotamais_dev_local -c "select version, success from flyway_schema_history order by installed_rank desc limit 1"
```
