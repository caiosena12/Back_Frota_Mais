# Prompt para o Claude Code do front-end: praça do pedágio e marcos de quilometragem (contrato 1.3)

> Copie tudo abaixo da linha e envie ao Claude Code aberto no repositório do front-end do Frota+.

---

# Frota+ front-end: acompanhar o contrato 1.3 da API (praça do pedágio e quilometragem da viagem)

Você vai trabalhar no **front-end do Frota+**, um sistema web de gestão de viagens, custos e rentabilidade para caminhoneiros autônomos e pequenas transportadoras. O projeto deixou de ser acadêmico e está virando um produto comercial (SaaS) para os primeiros clientes. Trate cada tela como algo que um transportador real vai usar com dados financeiros que não podem ser perdidos.

O **back-end** (repositório `caiosena12/Back_Frota_Mais`, Java/Spring Boot) é a **fonte da verdade** dos contratos e das regras de negócio. Ele acabou de evoluir para o **contrato HTTP 1.3**. Sua tarefa é fazer o front-end acompanhar **exatamente** esse contrato. Não invente campos, rotas nem regras.

Responda em português.

## 0. Antes de alterar qualquer coisa

1. Leia `README`, `CLAUDE.md`, `AGENTS.md` ou equivalentes e respeite o fluxo de trabalho definido no repositório.
2. Rode `git status`, veja a branch e os commits recentes. Preserve qualquer alteração local que não seja sua. Trabalhe numa branch própria (sugestão: `feat/pedagio-praca`) se isso não interferir em trabalho existente.
3. **Descubra a estrutura real**, sem presumir. Segundo a documentação do back-end, o front-end é **Angular**, publicado na **Vercel**, chama a API em `/api` com proxy no desenvolvimento e lê a URL da API pela variável `FROTA_API_URL` no build. **Confirme isso no código.** Identifique:
   - onde ficam os serviços HTTP (quem chama `/api/viagens/...`);
   - as interfaces e modelos TypeScript de viagem, pedágio e abastecimento;
   - os formulários (reativos ou template-driven), validadores e componentes de pedágio, de abertura, carregamento e finalização de viagem, de cancelamento e de viagem histórica;
   - as telas de detalhe ou histórico da viagem e de auditoria (alterações);
   - como erros da API são exibidos (o back-end devolve `{"status","erro","detalhes":[...]}`);
   - a ferramenta e o padrão de testes (Jasmine/Karma, Jest, Cypress, Playwright etc.).
4. Rode o build e os testes existentes para conhecer o estado inicial. Anote o resultado.
5. Procure **todos** os pontos que montam ou leem um pedágio (`pedagios`, `PedagioRequest`, `PedagioResponse` ou nomes equivalentes no seu código), inclusive a lista de pedágios da viagem histórica.
6. Verifique como o front-end já trata `kmInicialVazio`, `kmInicialCarregado` e `kmFinalCarregado`. **Esses campos já existiam na API**; talvez o front-end já os use. Ajuste só o que estiver faltando ou divergente.

Cuidados obrigatórios:

- Não apague funcionalidades nem testes. Não enfraqueça autenticação, guarda de rotas, perfis ou o tratamento de `401`/`403`.
- Não crie mocks, dados fictícios ou valores padrão inventados em telas que já usam a API real.
- Não faça refatorações amplas. Mexa só no necessário.
- Não altere credenciais nem arquivos de ambiente com segredos. Não faça deploy nem push sem autorização.

## 1. O que mudou no back-end

| Mudança | Tipo |
|---|---|
| Pedágio ganhou **`praca`** (nome da praça), **obrigatória em todo pedágio novo** | **Incompatível** |
| A resposta do pedágio passou a trazer `praca` (texto ou `null`) | Aditiva |
| Quilometragem da viagem (`kmInicialVazio`, `kmInicialCarregado`, `kmFinalCarregado`) | **Sem mudança na API**; o momento de envio de cada uma está documentado abaixo |

**Atenção à publicação:** a API recusa **campo desconhecido** com `400`. Por isso:
- front-end novo (enviando `praca`) contra API antiga (1.2) → `400` "Campo desconhecido: 'praca'.";
- front-end antigo (sem `praca`) contra API nova (1.3) → `400` "Informe o nome da praça de pedágio.".

**Back-end e front-end serão publicados juntos.** Não publique o front-end sozinho.

Convenções que já valiam e continuam valendo:
- `Authorization: Bearer <token>` em todas as rotas abaixo;
- datas `AAAA-MM-DD`, **sem horário**: não use `new Date().toISOString()`, que converte para UTC e muda o dia à noite no Brasil;
- inteiros (km) como **número inteiro do JSON**: sem aspas, pontos, vírgula ou decimal;
- dinheiro como número com até 2 casas;
- **`PUT` substitui o recurso inteiro**: campo omitido é apagado;
- `404` = inexistente, de outra empresa ou de caminhão não vinculado ao MOTORISTA.

## 2. Contrato exato: pedágios

### 2.1 Lançar: `POST /api/viagens/{viagemId}/pedagios` (DONO e MOTORISTA)

| Campo | Tipo | Obrigatório | Regra da API |
|---|---|---|---|
| `praca` | string | **sim** | até **120** caracteres; espaços das pontas são removidos; vazio ou só espaços → `400` |
| `data` | `AAAA-MM-DD` | sim | dentro do período da viagem; não no futuro |
| `valor` | number | sim | `> 0`, até 2 casas |

```json
{ "praca": "Palmital", "data": "2026-12-22", "valor": 18.90 }
```

Resposta `201`:

```json
{ "id": 731, "praca": "Palmital", "data": "2026-12-22", "valor": 18.90 }
```

### 2.2 Corrigir: `PUT /api/viagens/{viagemId}/pedagios/{id}`

Mesmo corpo do `POST`. **Envie sempre a praça atual** (o `PUT` substitui tudo). Resposta `200`, mesmo formato.

- Pedágio **com** praça: a praça é obrigatória e não pode ser apagada (`400`).
- Pedágio **antigo**, com `praca: null`: a correção pode omitir a praça (ela continua `null`) ou informá-la. Texto em branco nunca é aceito.
- MOTORISTA: só com a viagem em andamento (`403` em viagem encerrada). DONO: também em viagem encerrada (correção auditada).

### 2.3 Excluir: `DELETE /api/viagens/{viagemId}/pedagios/{id}`

Sem mudança: `204`, só com a viagem em andamento (`409` em encerrada).

### 2.4 Ler

Os pedágios vêm no detalhe da viagem, `GET /api/viagens/{id}` → `pedagios[]`:

```json
"pedagios": [
  { "id": 731, "praca": "Palmital", "data": "2026-12-22", "valor": 18.90 },
  { "id": 412, "praca": null,       "data": "2026-11-10", "valor": 12.40 }
]
```

`praca: null` = pedágio registrado antes desta versão. **Não há** rota de listagem própria de pedágios, e a listagem `GET /api/viagens` não traz lançamentos.

### 2.5 Viagem histórica: `POST /api/viagens/historicas` (só DONO)

Cada item de `pedagios` exige `praca`. Um item inválido recusa a operação inteira (`400`, nada é gravado).

```json
"pedagios": [ { "praca": "Palmital", "data": "2026-10-02", "valor": 310.50 } ]
```

### 2.6 Auditoria: `GET /api/viagens/{id}/alteracoes` (só DONO)

Formato inalterado. Para `entidade: "PEDAGIO"` pode aparecer `campo: "praca"` (`valorAnterior` e `valorNovo` em texto; `valorAnterior: null` numa inclusão). Se existir um mapa de rótulos de campo, acrescente `praca` → "Praça".

### 2.7 Erros de pedágio (`detalhes[0]`)

| Status | Mensagem / caso |
|---|---|
| `400` | `Informe o nome da praça de pedágio.` (ausente, `null`, vazia ou só espaços) |
| `400` | `praca: deve ter no máximo 120 caracteres` (na histórica: `pedagios[0].praca: ...`) |
| `400` | data fora do período ou no futuro, valor inválido, campo desconhecido, data com horário |
| `403` | MOTORISTA em viagem encerrada |
| `404` | viagem ou pedágio inexistente, de outra empresa ou sem vínculo |
| `409` | viagem finalizada (não aceita pedágio novo); exclusão em viagem encerrada |

## 3. Contrato exato: quilometragem da viagem (sem mudança na API)

Inteiros de `0` a `9999999` (odômetro, km). Campo não registrado volta `null`, **nunca zero**.

| Momento no fluxo | Rota | Campo | Regra |
|---|---|---|---|
| **1. Início** ("+ Nova Viagem") | `POST /api/viagens` | `kmInicialVazio` (sai vazio para buscar a carga) **e/ou** `kmInicialCarregado` (já sai carregado) | pelo menos um dos dois |
| **2. Carregamento** (viagem em andamento) | `PUT /api/viagens/{id}` | `kmInicialCarregado` | **maior** que `kmInicialVazio`; exigido antes de finalizar |
| **3. Fim** (descarga) | `POST /api/viagens/{id}/finalizar` | `kmFinalCarregado` | **obrigatório**; **maior** que o carregamento |
| Cancelamento (só DONO) | `POST /api/viagens/{id}/cancelar` | `kmFinalCarregado` | opcional; validado se vier |
| Correção de encerrada (só DONO) | `PUT /api/viagens/{id}` | os três | finalizada continua completa |

- O frete **sem deslocamento vazio** começa no carregamento: `kmInicialVazio` fica `null`. **Não copie** o km do carregamento para o km inicial nem o contrário: são marcos diferentes.
- Valores iguais são recusados: carregamento igual à saída, ou final igual ao carregamento, dão `400`.
- `PUT` de viagem **em andamento** com `kmFinalCarregado` ou `dataFim` → `400` (esses vêm pela finalização).
- `kmFinalVazio` e `rentabilidade.kmVazio`/`kmCarregado` são **calculados pela API**; só exiba.
- A **quilometragem do abastecimento** (`quilometragem`) é outra informação, do odômetro no momento do abastecimento. Não a confunda com os marcos da viagem nem preencha um a partir do outro.

**Abertura** (`201` → ViagemResponse):

```json
{ "caminhaoId": 12, "dataInicio": "2026-12-22", "origem": "Campinas/SP", "destino": "Santos/SP",
  "valorFrete": 5000.00, "kmInicialVazio": 150000, "consumoMedioVazio": 3.00 }
```

**Carregamento** (`200`). É o `PUT` completo: reenvie os dados atuais da viagem. O DONO reenvia `motoristaId` (ausente = sem motorista); o MOTORISTA omite o campo ou envia o próprio id.

```json
{ "dataInicio": "2026-12-22", "origem": "Campinas/SP", "destino": "Santos/SP", "valorFrete": 5000.00,
  "kmInicialVazio": 150000, "kmInicialCarregado": 150120, "consumoMedioVazio": 3.00, "motoristaId": 45 }
```

**Finalização** (`200`, `status: "FINALIZADA"`):

```json
{ "dataFim": "2026-12-23", "kmFinalCarregado": 150620, "consumoMedioCarregado": 2.50 }
```

**Resposta (trecho):**

```json
{ "kmInicialVazio": 150000, "kmFinalVazio": 150120, "kmInicialCarregado": 150120, "kmFinalCarregado": 150620 }
```

Mensagens de erro (`400`, `detalhes[0]`):
- `Informe a quilometragem inicial: do deslocamento vazio ou do carregamento.`
- `A quilometragem do carregamento deve ser maior que a da saída do deslocamento vazio.`
- `A quilometragem final deve ser maior que a do carregamento.`
- `Informe a quilometragem do carregamento antes da quilometragem final.`
- `Data final e quilometragem final são informadas na finalização da viagem.`
- `kmFinalCarregado: é obrigatório` / `Para finalizar a viagem, informe: ...`

Permissões: o MOTORISTA abre, registra o carregamento e finaliza viagens dos caminhões vinculados; não altera viagem encerrada (`403`) e não cancela. O DONO faz tudo e corrige viagens encerradas. **Não esconda nem libere ações além do que a API permite**; a API confere tudo de novo.

## 4. Comportamento esperado nas telas

**Pedágio (cadastro e edição):**
- Campo "Praça de pedágio" obrigatório, texto, `maxlength` 120, com contador ou aviso perto do limite.
- Validação visual: obrigatório e não só espaços (aplique `trim` antes de validar e de enviar).
- Na edição de um pedágio antigo (`praca: null`), o campo começa vazio, com uma indicação como "Praça não informada (registro antigo)". Deixar vazio deve ser permitido **só** nesse caso; nesse caso, envie `praca: null` ou omita o campo. Ao editar um pedágio que já tem praça, o campo é obrigatório.
- Na viagem histórica, cada linha de pedágio tem o campo de praça, obrigatório.

**Exibição:**
- Listas e detalhes de pedágios da viagem mostram a praça junto da data e do valor.
- `praca: null` → "Não informada" (ou equivalente discreto). **Nunca** invente, nunca mostre "null", "undefined" ou string vazia.
- Auditoria: rótulo legível para o campo `praca`.

**Viagem:**
- Abertura: oferecer o km de saída (vazio) e/ou o km de carregamento, conforme a viagem comece vazia ou carregada; exigir pelo menos um.
- Carregamento: ação clara na viagem em andamento para registrar o km do carregamento (pelo `PUT` completo, preservando os demais campos).
- Finalização: km final obrigatório.
- Validação visual coerente com a API: inteiros ≥ 0 e ≤ 9.999.999; carregamento > saída (quando houver saída); final > carregamento.
- Viagens antigas com algum marco `null`: exibir "Não informado", sem quebrar a tela, sem zero e sem cálculo local de distância a partir de `null`.

**Erros:** mostre `detalhes` da API de forma compreensível, perto do campo quando possível; não engula erros nem troque a mensagem por um texto genérico quando a API explica o problema.

## 5. Plano de implementação sugerido

1. Mapear os pontos (seção 0) e listar no início da resposta o que encontrou.
2. Atualizar os modelos: `praca: string` no request e `praca: string | null` na resposta do pedágio. Conferir os tipos dos marcos de km (`number | null` nas respostas).
3. Atualizar o serviço HTTP de pedágios (se ele monta o corpo campo a campo) e o da viagem histórica.
4. Atualizar formulários, validadores e mensagens de pedágio (novo e edição, com a exceção do registro antigo).
5. Atualizar listas, detalhes e auditoria para exibir a praça e o `null`.
6. Revisar abertura, carregamento, finalização e cancelamento quanto aos três marcos de km: envio no momento certo, validações e exibição de `null`.
7. Testes (seção 6).
8. Integração real com a API 1.3 local (seção 7).

## 6. Testes necessários

Use a ferramenta e o padrão já existentes no repositório.

- Modelo e serviço: o `POST` e o `PUT` de pedágio enviam `praca` (com `trim`); a viagem histórica envia `praca` em cada pedágio.
- Formulário de pedágio: inválido sem praça, só com espaços e com mais de 120 caracteres; válido com praça; edição de registro antigo aceita praça vazia e envia `null`; edição de registro com praça exige praça.
- Exibição: praça aparece na lista e no detalhe; `null` aparece como "Não informada".
- Viagem: km do carregamento menor ou igual ao de saída é inválido; km final menor ou igual ao do carregamento é inválido; finalização sem km final é bloqueada; viagem com marcos `null` renderiza sem erro.
- Erros da API (`400` com `detalhes`) são exibidos ao usuário.
- Regressão: abastecimentos (com `quilometragem`) e despesas extras continuam funcionando. A despesa extra **não** envia `praca`, porque a API recusaria.

## 7. Verificação da integração real

Com a API 1.3 rodando localmente (branch `feat/pedagio-praca` do back-end, `.\run-dev-frotamais.ps1` no Windows ou `./run-dev-frotamais.sh` no Codespaces) e o proxy de desenvolvimento apontando para ela:

1. Login como DONO; abrir uma viagem com km de saída; registrar o carregamento; lançar um pedágio com praça; finalizar com km final. Conferir no detalhe a praça e os três marcos.
2. Tentar lançar pedágio sem praça: a tela deve barrar antes. Se o envio chegar à API, a mensagem `Informe o nome da praça de pedágio.` precisa aparecer.
3. Como MOTORISTA vinculado: abrir, registrar o carregamento, lançar pedágio e finalizar; confirmar que ele não vê custo, lucro nem margem e não edita a viagem finalizada.
4. Viagem histórica com pedágio e praça.
5. Abrir uma viagem ou pedágio antigo (sem praça ou sem algum marco): a tela não quebra e mostra "Não informada" ou "Não informado".

Relate o que foi verificado de verdade e o que não foi. Não afirme comportamento sem evidência.

## 8. Critérios de conclusão

- [ ] Estrutura real do repositório analisada e descrita antes das mudanças.
- [ ] `praca` no cadastro e na edição de pedágios (inclusive na viagem histórica), com as validações da seção 4.
- [ ] Praça exibida nas listas, nos detalhes e na auditoria; `null` tratado.
- [ ] KM de saída e/ou carregamento na abertura, carregamento pelo `PUT` da viagem em andamento e KM final na finalização, com validações visuais coerentes com a API.
- [ ] Viagens e pedágios antigos exibidos sem quebrar e sem valores inventados.
- [ ] Mensagens de erro da API compreensíveis.
- [ ] Autenticação, perfis e isolamento preservados; nenhum mock em fluxo que usa a API real.
- [ ] Testes adicionados ou atualizados e passando; build passando; resultados reais informados.
- [ ] Integração real com a API 1.3 verificada (seção 7), ou explicado o que impediu.
- [ ] Nenhum deploy ou push sem autorização; registrado que front e back serão publicados juntos.
