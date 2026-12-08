# C4 — Nivel 2: Containers

```mermaid
flowchart TB
    subgraph cliente[" "]
        APP["App / Portal do comerciante"]
    end

    GW["API Gateway<br/><i>Kong ou AWS API Gateway</i><br/>TLS, authn, rate limit"]

    subgraph escrita["Contexto: Lancamentos (write model)"]
        MSL["ms-lancamentos<br/><i>Spring Boot 4 / Java 21</i><br/>POST /lancamentos"]
        DBL[("PostgreSQL<br/>lancamento + outbox_event")]
        RELAY["Outbox Relay<br/><i>@Scheduled no mesmo processo</i>"]
    end

    KAFKA{{"Kafka<br/>fluxo-caixa.lancamentos.v1<br/>6 particoes, chave = merchantId"}}
    DLT{{"...-dlt<br/>dead letter"}}

    subgraph leitura["Contexto: Consolidado (read model)"]
        MSC["ms-consolidado<br/><i>Spring Boot 4 / Java 21</i><br/>GET /consolidado"]
        DBC[("PostgreSQL<br/>saldo_diario + evento_processado")]
        REDIS[("Redis<br/>cache de leitura, TTL 60s")]
    end

    IDP["Keycloak<br/>OIDC / JWKS"]
    OBS["Prometheus + Grafana<br/>OpenTelemetry"]

    APP -->|HTTPS| GW
    GW -->|JWT| MSL
    GW -->|JWT| MSC
    MSL -->|"mesma transacao"| DBL
    RELAY -->|"le pendentes<br/>FOR UPDATE SKIP LOCKED"| DBL
    RELAY -->|publica| KAFKA
    KAFKA -->|consome| MSC
    MSC -->|"upsert atomico"| DBC
    MSC <-->|"get / evict"| REDIS
    KAFKA -.->|"esgotou retry"| DLT
    MSC -.->|"somente no rebuild"| MSL
    MSL -.->|valida token| IDP
    MSC -.->|valida token| IDP
    MSL -.->|metricas e traces| OBS
    MSC -.->|metricas e traces| OBS

    classDef sync fill:#e8f0fe,stroke:#1a73e8
    classDef async fill:#fef7e0,stroke:#f29900
    class KAFKA,DLT async
```

## Containers

| Container | Tecnologia | Responsabilidade | Porque esta separado |
|---|---|---|---|
| **API Gateway** | Kong / AWS API GW | TLS, autenticacao, rate limit, roteamento | Tira responsabilidade transversal dos servicos |
| **ms-lancamentos** | Spring Boot 4, Java 21 | Receber e persistir lancamentos; publicar eventos | Perfil de escrita, SLO de 99,9%, durabilidade total |
| **PostgreSQL (lancamentos)** | PostgreSQL 16 | Livro append-only + outbox | ACID e obrigatorio quando se trata de dinheiro |
| **Outbox Relay** | `@Scheduled` no proprio servico | Entregar ao Kafka o que a transacao gravou | Componente separado, processo compartilhado: menos infra para o mesmo efeito |
| **Kafka** | Kafka 4 (KRaft) | Transporte duravel e **replayavel** | Retencao permite reconstruir o read model |
| **ms-consolidado** | Spring Boot 4, Java 21 | Agregar eventos e servir o relatorio | Perfil de leitura, 50 req/s, SLO de 95% |
| **PostgreSQL (consolidado)** | PostgreSQL 16 | Read model + deduplicacao | Banco proprio: impede acoplamento pelo schema |
| **Redis** | Redis 7 | Cache de leitura | Absorve o pico; e otimizacao, nao dependencia critica |
| **Keycloak** | OIDC | Emissao e rotacao de chaves | Authn fora do codigo de negocio |

## Decisoes visiveis no diagrama

**Dois bancos, nao um.** Um schema compartilhado seria o acoplamento mais caro de desfazer:
cada mudanca de tabela viraria negociacao entre times, e a queda de um banco derrubaria os
dois servicos. Com bancos separados, a unica integracao possivel e o evento.

**O relay roda dentro do ms-lancamentos.** Debezium/CDC seria mais desacoplado e e o caminho
natural em escala, mas acrescenta Kafka Connect ao ambiente. Nesta carga o relay com
`FOR UPDATE SKIP LOCKED` entrega o mesmo resultado com uma peca a menos de infraestrutura
(ADR-0003).

**A seta pontilhada de volta (consolidado para lancamentos) existe so no rebuild.**
Nao esta no caminho de leitura: o ms-lancamentos pode estar fora do ar sem afetar nenhuma
consulta de saldo.

**A DLT impede que uma mensagem envenenada pare uma particao** — e com ela, o consolidado
de todos os comerciantes daquela particao.
