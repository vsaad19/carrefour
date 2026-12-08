# Fluxo de Caixa — Controle de Lancamentos e Consolidado Diario

Solucao para o desafio de Arquiteto de Solucoes: um comerciante registra os lancamentos
(creditos e debitos) do seu caixa e consulta o saldo diario consolidado.

Dois servicos, desenhados a partir do requisito nao funcional que define todo o resto:

> O servico de controle de lancamento **nao deve ficar indisponivel** se o sistema de
> consolidado diario cair. Em dias de picos, o servico de consolidado diario recebe
> **50 requisicoes por segundo**, com no maximo **5% de perda** de requisicoes.

| Servico | Papel | Porta | SLO |
|---|---|---|---|
| **ms-lancamentos** | Livro append-only de creditos e debitos. Fonte da verdade. | 8081 | 99,9% · p95 < 300 ms |
| **ms-consolidado** | Relatorio de saldo diario. Read model derivado. | 8082 | ≥ 95% · p95 < 200 ms · 50 req/s |

---

## Como a arquitetura responde ao requisito

```mermaid
flowchart LR
    C["Comerciante"] -->|"POST /lancamentos"| L["ms-lancamentos"]
    L -->|"mesma transacao"| DB[("PostgreSQL<br/>lancamento + outbox")]
    DB -->|relay| K{{"Kafka"}}
    K --> S["ms-consolidado"]
    S --> DC[("PostgreSQL<br/>saldo_diario")]
    S <--> R[("Redis")]
    C -->|"GET /consolidado"| S

    style K fill:#fef7e0,stroke:#f29900
```

**Nenhuma chamada sincrona do lancamento para o consolidado.** O `201 Created` sai antes
de qualquer contato com o broker. Se o consolidado inteiro sumir, a escrita segue aceitando
normalmente e o sistema converge quando ele voltar.

O evento e gravado na **mesma transacao** do lancamento (Transactional Outbox) — nunca
existe lancamento no livro sem o evento correspondente. A entrega e at-least-once, e o
consumidor deduplica por `eventId`, de modo que reentrega nao infla o saldo.

| Componente fora do ar | Escrita de lancamento | Leitura do consolidado |
|---|---|---|
| ms-consolidado | **ok** | indisponivel |
| Kafka | **ok** (eventos acumulam na outbox) | serve dados defasados |
| Redis | ok | ok, com latencia maior |
| ms-lancamentos | indisponivel | **ok** |

---

## Como rodar localmente

**Pre-requisitos:** Docker e Docker Compose. Nada mais — o build acontece dentro do container,
e o repositorio traz o Maven Wrapper (`./mvnw`) para quem quiser compilar fora dele com um JDK 21+.

```bash
make up
```

Isso sobe Postgres (um por servico), Kafka, Redis, os dois servicos, Prometheus e Grafana.

| O que | Onde |
|---|---|
| Swagger — lancamentos | http://localhost:8081/swagger-ui.html |
| Swagger — consolidado | http://localhost:8082/swagger-ui.html |
| Grafana | http://localhost:3000 |
| Prometheus | http://localhost:9090 |
| Health | `/actuator/health` · Metricas: `/actuator/prometheus` |

> Se alguma porta ja estiver em uso na sua maquina, copie `deploy/.env.example` para
> `deploy/.env` e ajuste. Exemplo: `PORTA_PG_LANCAMENTOS=55432 make up`.

### Teste de fumaca ponta a ponta

```bash
make smoke
```

Registra um lancamento, espera o evento atravessar outbox → Kafka → read model e confirma
que o saldo consolidado mudou.

### Usando a API na mao

```bash
TOKEN=$(make -s token)
```

Registrar um credito:

```bash
curl -X POST http://localhost:8081/api/v1/lancamentos -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -H "Idempotency-Key: $(uuidgen)" -d '{"tipo":"CREDITO","valor":1500.50,"moeda":"BRL","dataCompetencia":"2026-12-07","descricao":"venda balcao","categoria":"VENDA_CARTAO"}'
```

Consultar o saldo do dia:

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8082/api/v1/consolidado/2026-12-07
```

```json
{
  "merchantId": "11111111-1111-1111-1111-111111111111",
  "data": "2026-12-07",
  "totalCreditos": 1500.5000,
  "totalDebitos": 0.0000,
  "saldo": 1500.5000,
  "qtdLancamentos": 1,
  "moeda": "BRL",
  "asOf": "2026-12-07T13:45:30.123456Z"
}
```

`asOf` e o momento do ultimo evento aplicado. O consolidado e **eventualmente consistente**
e diz isso de forma explicita, em vez de deixar o cliente supor.

> O endpoint `/dev/token` existe **apenas** no profile `dev`. Em producao o token e emitido
> pelo Keycloak e validado por JWKS — o bean nem e criado.

### Derrubar

```bash
make down
```

---

## Testes

```bash
make test      # unitarios — rapidos, sem Docker
make verify    # unitarios + integracao com Postgres e Kafka reais (Testcontainers)
```

**30 testes**, nenhum mock de banco ou broker nos testes de integracao:

| Suite | O que prova |
|---|---|
| `LancamentoTest` (8) | regras do agregado: valor positivo, precisao de 4 casas, estorno mantendo a data de competencia |
| `EventoLancamentoV1Test` — produtor (3) | o contrato v1 nao perdeu campo nem precisao |
| `LancamentoApiIT` (8) | idempotencia, estorno, dia fechado, isolamento multi-tenant, autorizacao por papel |
| `OutboxRelayIT` (1) | o evento gravado na transacao chega ao Kafka com a chave de particao correta |
| `EventoLancamentoV1Test` — consumidor (3) | le o evento documentado e tolera campos novos |
| `ConsolidacaoIT` (7) | agregacao, **reentrega nao soma duas vezes**, estorno compensa no dia original, API com `asOf` |

### Teste de carga

```bash
make carga     # exige k6 instalado
```

Resultado da execucao de referencia: [docs/nfr/teste-carga.md](docs/nfr/teste-carga.md).

---

## Documentacao

Toda a documentacao de projeto esta neste repositorio, como pede o enunciado.

### Requisitos e dominio
- [Analise do desafio](docs/analise-do-desafio.md) — leitura do enunciado e o que ele realmente avalia
- [Dominios funcionais e capacidades de negocio](docs/dominios-e-capacidades.md)
- [Requisitos funcionais e nao funcionais refinados](docs/requisitos.md)

### Arquitetura
- [C4 — Contexto](docs/architecture/c4-01-contexto.md)
- [C4 — Containers](docs/architecture/c4-02-containers.md)
- [C4 — Componentes](docs/architecture/c4-03-componentes.md)
- [Fluxos (diagramas de sequencia)](docs/architecture/c4-04-sequencias.md)
- [Modelo de dados](docs/architecture/modelo-de-dados.md)

### Decisoes
- [ADRs — 9 decisoes com alternativas descartadas](docs/adr/README.md)

### Requisitos nao funcionais
- [SLOs, SLIs e error budget](docs/nfr/slo.md)
- [Teste de carga](docs/nfr/teste-carga.md)

### Diferenciais do enunciado
- [Modelo de ameacas e criterios de seguranca para integracao](docs/seguranca/threat-model.md)
- [Estimativa de custos e licencas](docs/custos/estimativa.md)
- [Arquitetura de transicao (migracao de legado)](docs/transicao/arquitetura-de-transicao.md)
- [Evolucoes futuras e divida tecnica conhecida](docs/futuro/evolucoes.md)

### Contrato entre os servicos
- [Schema do evento v1](docs/contracts/lancamento-evento-v1.schema.json) · [exemplos](docs/contracts/exemplos.md)

---

## Stack e por que

| Camada | Escolha | Motivo (detalhe no ADR) |
|---|---|---|
| Linguagem | Java 21 | LTS, ecossistema maduro para transacao e resiliencia |
| Framework | **Spring Boot 4.2** | Resiliencia nativa (`@Retryable`, `@ConcurrencyLimit`) dispensa Resilience4j; virtual threads; starters granulares ([ADR-0008](docs/adr/0008-spring-boot-4-java-21.md)) |
| Banco | PostgreSQL 16, um por servico | ACID para dinheiro; bancos separados impedem acoplamento por schema ([ADR-0005](docs/adr/0005-postgres-e-upsert-atomico.md)) |
| Mensageria | Kafka 4 (KRaft) | Retencao e replay viabilizam reconstruir o read model ([ADR-0002](docs/adr/0002-comunicacao-assincrona-por-eventos.md)) |
| Cache | Redis 7 | Absorve o pico; tratado como dependencia degradavel ([ADR-0009](docs/adr/0009-cache-como-dependencia-degradavel.md)) |
| Migrations | Flyway 12 | Schema versionado, aplicado na partida |
| AuthN/Z | OAuth2 / JWT (Keycloak) | RBAC por papel, isolamento por `merchant_id` do token |
| Observabilidade | Micrometer + Prometheus + Grafana | SLIs e metricas de negocio, nao so de infra |
| Testes | JUnit 5, Testcontainers 2, k6 | Postgres e Kafka reais; carga reproduzivel |

---

## Estrutura do repositorio

```
.
├── docs/                      documentacao de projeto (C4, ADRs, NFR, seguranca, custos)
├── services/
│   ├── ms-lancamentos/        write model — livro append-only + outbox
│   └── ms-consolidado/        read model — projecao + cache
├── deploy/
│   ├── docker-compose.yml     ambiente local completo
│   ├── k8s/                   manifests de producao (HPA, PDB, NetworkPolicy)
│   └── observability/         Prometheus, Grafana, alertas de SLO
├── load-test/k6/              prova dos 50 req/s
├── scripts/smoke.sh           teste ponta a ponta
└── Makefile
```

Cada servico segue a mesma divisao interna:

```
api/              borda HTTP — controllers, DTOs, tratamento de erro
application/      casos de uso e contratos de evento
domain/           agregados e regras de negocio (sem dependencia de framework)
infrastructure/   persistencia, mensageria, cache, seguranca, clientes HTTP
```

---

## As cinco decisoes que mais importam

1. **Nada sincrono entre os dois servicos.** Outbox + Kafka. E o que cumpre o requisito de
   isolamento de falha, e nao uma preferencia por microsservicos.
2. **O livro de lancamentos e imutavel.** Correcao e contra-lancamento, nunca UPDATE.
   Preserva auditoria e mantem o replay valido.
3. **Idempotencia em dois niveis** — `Idempotency-Key` do cliente e `eventId` do broker.
   Ambas garantidas por constraint no banco, nao por checagem na aplicacao.
4. **O consolidado e descartavel.** `POST /consolidado/reprocessamentos` reconstroi
   qualquer periodo. E essa reversibilidade que torna a consistencia eventual aceitavel.
5. **`BigDecimal` e `numeric(19,4)`, nunca `double`.** Valor sempre positivo, sinal
   derivado do tipo.
