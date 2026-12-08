# Análise do Desafio — Arquiteto de Soluções (Fluxo de Caixa)

## 1. Resumo do que é pedido

**Descritivo (1 parágrafo no enunciado, propositalmente enxuto):**
> Um comerciante precisa controlar seu fluxo de caixa diário com os lançamentos (débitos e créditos), e precisa de um relatório que disponibilize o saldo diário consolidado.

**Dois serviços de negócio explicitamente nomeados:**
1. Serviço de **controle de lançamentos** (escrita, alto volume, fonte da verdade)
2. Serviço de **consolidado diário** (leitura/relatório, derivado)

O enunciado é curto de propósito. O que está sendo avaliado **não é o CRUD** — é a sua capacidade de decompor domínio, justificar escolhas e tratar requisitos não funcionais.

---

## 2. O requisito que define toda a arquitetura

> "O serviço de controle de lançamento **não deve ficar indisponível** se o sistema de consolidado diário cair. Em dias de picos, o serviço de consolidado diário recebe **50 requisições por segundo**, com no máximo **5% de perda** de requisições."

Isso não é um detalhe — é o coração do teste. Traduzindo para decisões arquiteturais:

| Frase do enunciado | Decisão arquitetural exigida |
|---|---|
| Lançamento não cai se consolidado cair | **Desacoplamento assíncrono** entre os dois serviços. Nada de chamada HTTP síncrona de Lançamento → Consolidado. Broker (Kafka/RabbitMQ/SQS) ou Outbox + worker |
| …e vice-versa (implícito) | **Bulkhead + Circuit Breaker + Timeout** em qualquer borda de integração |
| 50 req/s em pico | Dimensionamento explícito: réplicas, HPA, cache de leitura. 50 req/s é **baixo** — o ponto não é escala bruta, é você *demonstrar o cálculo* |
| ≤5% de perda tolerada | SLO formalizado: **disponibilidade ≥ 95%** no serviço de consolidado. Isso autoriza degradação graciosa (retornar saldo levemente defasado) e justifica **consistência eventual** |

**Armadilha clássica:** candidatos implementam o consolidado como um `SELECT SUM(...)` em tempo real na mesma tabela de lançamentos. Isso acopla os dois serviços no banco, quebra o requisito de isolamento de falha e não escala. É o erro que mais reprova.

### Dimensionamento (mostre a conta no documento)
- Pico: 50 req/s no consolidado. Latência alvo p95 = 200 ms → `concorrência = 50 × 0,2 = 10` requisições simultâneas.
- Com ~50 req/s por pod em leitura cacheada → **2 a 3 réplicas** + HPA (min 2, max 6) já cobrem com folga.
- Perda ≤5% permite SLO 95%, mas projete para 99,5% para ter margem de erro orçamentária.
- Consolidado é leitura de agregados → **cache (Redis) com TTL curto** ou materialização por evento. Hit ratio esperado >90%.

---

## 3. Mapeamento de domínios funcionais e capacidades

Esta é a primeira exigência da lista de obrigatórios — e a que mais pesa na nota.

### Core Domain
**Cash Flow Management**

| Subdomínio | Tipo | Capacidades de negócio |
|---|---|---|
| **Lançamentos** (Cash Entry) | Core | Registrar crédito/débito; estornar lançamento; categorizar; consultar extrato por período |
| **Consolidação Diária** (Daily Balance) | Core | Calcular saldo diário; fechar o dia; reprocessar período; expor relatório consolidado |
| **Identidade & Acesso** | Supporting | Autenticar comerciante; autorizar escopo por `merchantId` |
| **Notificação / Relatório** | Generic | Exportar relatório (CSV/PDF); notificar fechamento do dia |

### Bounded Contexts e linguagem ubíqua
- `Lançamento` (Entry): `id`, `merchantId`, `tipo` (CREDITO|DEBITO), `valor`, `moeda`, `dataCompetencia`, `descricao`, `categoria`, `status`, `idempotencyKey`.
- `Consolidado` (DailyBalance): `merchantId`, `data`, `totalCreditos`, `totalDebitos`, `saldo`, `qtdLancamentos`, `versao`, `atualizadoEm`.

**Regra de ouro:** o Consolidado é um **read model derivado**, nunca fonte da verdade. A fonte da verdade é o livro de Lançamentos (append-only / imutável — estorno é um novo lançamento, não um UPDATE).

---

## 4. Requisitos funcionais refinados (o enunciado pede "refinamento")

**Lançamentos**
- RF01 — Registrar lançamento (crédito ou débito) com valor > 0, moeda e data de competência
- RF02 — Garantir **idempotência** no registro (chave de idempotência obrigatória — evita duplicidade em retry)
- RF03 — Consultar lançamentos por comerciante e período (paginado)
- RF04 — Estornar lançamento gerando um contra-lançamento rastreável (`estornoDe`)
- RF05 — Impedir lançamento em dia já fechado (ou exigir lançamento de ajuste em data corrente)

**Consolidado**
- RF06 — Consultar saldo consolidado de um dia
- RF07 — Consultar série consolidada de um intervalo de datas
- RF08 — Reprocessar (rebuild) o consolidado de um período a partir dos lançamentos
- RF09 — Expor o `asOf` (momento do último evento processado) na resposta — **honestidade sobre consistência eventual**

**Transversais**
- RF10 — Autenticação por token; todo dado é isolado por `merchantId` (multi-tenant lógico)
- RF11 — Auditoria de quem lançou o quê e quando

## 5. Requisitos não funcionais formalizados

| Categoria | Meta | Como medir |
|---|---|---|
| Disponibilidade — Lançamentos | 99,9% | Uptime probe; independe do consolidado |
| Disponibilidade — Consolidado | ≥95% (enunciado) / alvo 99,5% | Taxa de erro HTTP 5xx |
| Throughput — Consolidado | 50 req/s sustentados em pico | Teste de carga (k6/Gatling) no repositório |
| Latência | p95 ≤ 200 ms (leitura), ≤ 300 ms (escrita) | Histograma Prometheus |
| Perda de requisição | ≤5% | `(5xx + timeouts) / total` |
| Consistência do consolidado | Eventual, lag p95 ≤ 5 s | Idade do último evento processado |
| Durabilidade do lançamento | Zero perda | Outbox transacional + broker com ack |
| Segurança | OAuth2/JWT, TLS, dados sensíveis cifrados em repouso | Checklist + testes |
| Observabilidade | Trace ponta a ponta com `correlationId` | OpenTelemetry |
| Custo | Documentado | Estimativa mensal por ambiente |

---

## 6. Arquitetura alvo proposta

### Estilo
**Microsserviços (dois serviços de negócio) + comunicação assíncrona por eventos + CQRS leve.**

Justificativa (escreva assim no documento): o enunciado exige **isolamento de falha e perfis de carga distintos** entre escrita e leitura — essa é a única justificativa legítima para separar em microsserviços aqui. Um monólito modular seria defensável, mas violaria o requisito explícito de independência de disponibilidade entre os dois serviços no mesmo processo.

### Componentes

```
                      ┌──────────────┐
   Cliente ──TLS──▶   │ API Gateway  │ ── authn/authz, rate limit, roteamento
                      └──────┬───────┘
                   ┌─────────┴──────────┐
                   ▼                    ▼
        ┌────────────────────┐   ┌──────────────────────┐
        │ ms-lancamentos     │   │ ms-consolidado       │
        │ (write model)      │   │ (read model)         │
        │ - POST /lancamentos│   │ - GET /consolidado   │
        │ - GET  /lancamentos│   │ - POST /reprocessar  │
        └─────────┬──────────┘   └──────────┬───────────┘
                  │                         │
          ┌───────▼────────┐        ┌───────▼────────┐
          │ PostgreSQL     │        │ PostgreSQL     │
          │ entries        │        │ daily_balance  │
          │ outbox         │        └───────┬────────┘
          └───────┬────────┘                │
                  │ outbox relay            │ cache
                  ▼                         ▼
          ┌───────────────────────┐   ┌──────────┐
          │ Kafka: entry.created  │──▶│ Redis    │
          │        entry.reversed │   └──────────┘
          └───────────────────────┘
```

### Fluxo de escrita (garantia de durabilidade)
1. `POST /lancamentos` com `Idempotency-Key`
2. Transação única: `INSERT entries` + `INSERT outbox` → **Transactional Outbox** (evita dual-write)
3. Relay (Debezium CDC ou poller) publica em `entry.created`
4. Responde `201` — **sem esperar o consolidado**. É aqui que o requisito de independência é cumprido.

### Fluxo de consolidação
1. Consumidor lê `entry.created` (consumer group, offset commit após persistir)
2. Aplica upsert incremental em `daily_balance` (`saldo += valor`), com **deduplicação por `entryId`** → processamento idempotente, tolerante a redelivery at-least-once
3. Invalida/atualiza cache Redis da chave `merchantId:data`

### Fluxo de leitura (50 req/s)
`GET /consolidado?data=` → Redis (hit) → fallback Postgres → resposta com `asOf`.
Se o Kafka estiver fora: o consolidado continua **servindo dados defasados** em vez de falhar (degradação graciosa). Se o Postgres do consolidado cair, Lançamentos **não é afetado**.

### Resiliência — padrões a citar explicitamente
- **Transactional Outbox** — consistência entre banco e broker
- **Idempotent Consumer** — tabela `processed_events`
- **Circuit Breaker + Timeout + Retry com backoff exponencial e jitter** (Resilience4j)
- **Bulkhead** — pools separados por dependência
- **DLQ** — eventos envenenados não travam a partição
- **Health checks** liveness/readiness distintos; readiness do consolidado não derruba o pod por lag de Kafka
- **Graceful degradation** — resposta `stale` sinalizada no payload

---

## 7. Stack recomendada e justificativa

| Camada | Escolha | Por quê (e a alternativa descartada) |
|---|---|---|
| Linguagem | Java 21 + Quarkus (ou Spring Boot 3) | Produtividade, ecossistema maduro de resiliência; Quarkus dá startup rápido e imagem nativa para escalar em pico. *Alternativa: Node/Go — descartada por menor padronização de padrões enterprise no time* |
| Banco | PostgreSQL (uma instância/schema por serviço) | ACID na escrita, agregações baratas. *Alternativa: Mongo — descartada, dinheiro exige transação forte* |
| Broker | Kafka | Retenção + replay (essencial para o `POST /reprocessar`), particionamento por `merchantId` garante ordem por comerciante. *Alternativa: RabbitMQ — simples, mas sem replay nativo* |
| Cache | Redis | Leitura de consolidado em pico |
| Gateway | Kong / AWS API Gateway | Rate limit, authn centralizada |
| AuthN/Z | Keycloak (OAuth2/OIDC + JWT) | Padrão de mercado, RBAC por escopo |
| Observabilidade | OpenTelemetry + Prometheus + Grafana + Loki/Tempo | Trace ponta a ponta, SLO dashboards |
| Orquestração | Kubernetes (EKS) + HPA | Escala horizontal declarativa |
| CI/CD | GitHub Actions → ECR → ArgoCD (GitOps) | Entrega rastreável |
| IaC | Terraform | Infra versionada |
| Testes | JUnit + Testcontainers + Pact (contrato) + k6 (carga) | Cobre unidade, integração real, contrato e NFR |

**Tipo de valor monetário:** `BigDecimal` / `NUMERIC(19,4)` em centavos ou decimal exato. Nunca `double`. Isso é verificado.

---

## 8. Segurança (item "Critérios de segurança para consumo de serviços" — diferencial)

- TLS 1.3 em todas as bordas; mTLS entre serviços internos (service mesh opcional)
- OAuth2 Client Credentials entre serviços; JWT do usuário propagado com escopo `merchant:{id}`
- Autorização **por recurso**: todo query filtra por `merchantId` do token — nunca do path sem validação (evita IDOR)
- Rate limiting e quota por cliente no gateway
- Secrets em Vault/AWS Secrets Manager; nenhum segredo em repositório
- Validação de entrada (Bean Validation), proteção contra injection via ORM parametrizado
- Dados em repouso cifrados (KMS); PII minimizada
- Auditoria imutável de lançamentos; logs sem dados sensíveis
- SAST/DAST + SCA (Dependabot/Trivy) no pipeline
- LGPD: base legal, retenção definida, direito de acesso

---

## 9. Arquitetura de transição (diferencial)

Se houver legado monolítico de caixa:
1. **Strangler Fig** — gateway roteia `/lancamentos` para o novo serviço, resto permanece no legado
2. **CDC no legado** (Debezium) publicando no mesmo tópico `entry.created` → consolidado novo é alimentado pelas duas fontes
3. **Dual-run + reconciliação** — consolidado novo e legado calculados em paralelo, divergência monitorada por N dias
4. **Cutover** por comerciante (canary por tenant), com rollback por feature flag
5. **Descomissionamento** do módulo legado após janela de verificação

---

## 10. Estimativa de custos (diferencial — poucos candidatos entregam)

Ordem de grandeza mensal, AWS, ambiente produtivo para esta carga:

| Item | Config | USD/mês (aprox.) |
|---|---|---|
| EKS control plane | 1 cluster | 73 |
| Nodes | 3 × t3.medium | 100 |
| RDS PostgreSQL | db.t3.small Multi-AZ | 120 |
| MSK / Kafka | 2 brokers kafka.t3.small | 150 |
| ElastiCache Redis | cache.t3.micro | 25 |
| ALB + Gateway | — | 30 |
| Observabilidade | CloudWatch/Grafana Cloud free-ish | 50 |
| **Total** | | **≈ 550 USD/mês** |

Alternativa serverless (Lambda + DynamoDB + EventBridge) cai para ~80 USD/mês nessa carga — cite o trade-off: menor custo e operação, maior lock-in e menor controle de latência de cold start. **Licenças:** stack 100% open source, custo zero de licenciamento.

---

## 11. Riscos e armadilhas que reprovam

| Risco | Mitigação |
|---|---|
| Consolidado lendo direto da tabela de lançamentos | Bancos/schemas separados, comunicação só por evento |
| Chamada síncrona Lançamento → Consolidado | Outbox + broker |
| Dual-write (salvar no banco e publicar no broker em passos separados) | Transactional Outbox |
| Duplicidade por retry do cliente | `Idempotency-Key` persistida |
| Duplicidade por redelivery do broker | Idempotent consumer com `processed_events` |
| `double` para dinheiro | `BigDecimal` / inteiro em centavos |
| Fuso horário no "dia" do consolidado | Definir e documentar o timezone do comerciante; armazenar UTC + `dataCompetencia` local |
| Entregar só código, sem documentação arquitetural | README + C4 + ADRs no repositório — **é requisito obrigatório** |
| Não ter testes | Reprovação direta ("caso os requisitos obrigatórios não sejam atendidos, o teste será descartado") |

---

## 12. Checklist de entrega (obrigatórios do enunciado)

- [ ] Mapeamento de domínios funcionais e capacidades de negócio → seção 3
- [ ] Refinamento de requisitos funcionais e não funcionais → seções 4 e 5
- [ ] Desenho da solução completo (Arquitetura Alvo) → **C4 níveis 1, 2 e 3** + diagrama de sequência dos dois fluxos
- [ ] Justificativa de escolhas de tecnologia e padrão arquitetural → seção 7 + **ADRs numerados**
- [ ] Implementação na linguagem de domínio
- [ ] Testes (unitário, integração com Testcontainers, contrato, carga comprovando 50 req/s)
- [ ] README com funcionamento e **como rodar localmente** (`docker compose up` que sobe tudo)
- [ ] Repositório público no GitHub
- [ ] Toda documentação dentro do repositório

**Diferenciais:**
- [ ] Arquitetura de transição → seção 9
- [ ] Estimativa de custos e licenças → seção 10
- [ ] Monitoramento e observabilidade → SLOs, dashboards, alertas
- [ ] Critérios de segurança para integração → seção 8

**Estrutura de repositório sugerida:**
```
/README.md                  ← visão, como rodar, endpoints
/docs
  /architecture
    c4-contexto.md|png
    c4-containers.md|png
    c4-componentes.md|png
    sequencia-lancamento.md
    sequencia-consolidacao.md
  /adr
    0001-microsservicos-vs-monolito.md
    0002-kafka-como-broker.md
    0003-transactional-outbox.md
    0004-consistencia-eventual-no-consolidado.md
    0005-postgres-para-ambos-os-servicos.md
  /nfr
    slo.md
    teste-carga.md  ← resultado do k6
  /seguranca
    threat-model.md
  /custos
    estimativa.md
  /transicao
    strangler.md
  /futuro
    evolucoes.md
/services/ms-lancamentos
/services/ms-consolidado
/deploy/docker-compose.yml
/deploy/k8s
/load-test/k6
```

---

## 13. Evoluções futuras (o enunciado pede explicitamente)

Dedique uma seção a isso — é barato de escrever e pontua:
- **Event Sourcing completo** no livro de lançamentos, com snapshots — habilita auditoria temporal e replay total
- **Particionamento temporal** (`PARTITION BY RANGE (data_competencia)`) e tiering para S3/Athena em dados frios
- **Projeções adicionais** sobre o mesmo stream: consolidado mensal, por categoria, previsão de fluxo
- **Multi-moeda** com taxa de câmbio na data de competência
- **Conciliação bancária** via Open Finance
- **Alertas preditivos** de saldo negativo (ML sobre a série histórica)
- **Multi-região ativa-ativa** com Kafka MirrorMaker, caso o SLA suba para 99,99%
- **Service mesh** (Istio/Linkerd) para mTLS e políticas de tráfego sem código
- **FinOps** — rótulos de custo por tenant, rightsizing automático

---

## 14. Como priorizar se o tempo for curto

Ordem de valor por esforço:

1. **Documentação arquitetural** (C4 + ADRs + NFR). É o que está sendo avaliado — o cargo é de arquiteto, não de dev.
2. **Os dois serviços com o fluxo assíncrono funcionando** ponta a ponta via docker-compose.
3. **Idempotência + outbox** — demonstram maturidade mais do que qualquer feature extra.
4. **Teste de carga provando 50 req/s** com o resultado versionado no repositório.
5. Testes unitários e de integração nos agregados de domínio.
6. Segurança (JWT + isolamento por tenant).
7. Diferenciais (custos, transição, observabilidade) — como documento, sem precisar implementar.

Explicitar "o que eu faria com mais tempo" é incentivado pelo próprio enunciado e não conta contra você.
