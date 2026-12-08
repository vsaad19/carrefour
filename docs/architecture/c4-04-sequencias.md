# Fluxos — diagramas de sequencia

## 1. Registro de lancamento (caminho feliz)

```mermaid
sequenceDiagram
    autonumber
    participant C as Comerciante
    participant GW as API Gateway
    participant L as ms-lancamentos
    participant DB as PostgreSQL (lancamentos)
    participant R as Outbox Relay
    participant K as Kafka
    participant S as ms-consolidado
    participant DC as PostgreSQL (consolidado)

    C->>GW: POST /api/v1/lancamentos<br/>Idempotency-Key: abc
    GW->>GW: valida JWT, rate limit
    GW->>L: encaminha com claims
    L->>DB: SELECT por (merchant, chave)
    DB-->>L: nao existe
    rect rgb(232, 240, 254)
        note over L,DB: UMA transacao
        L->>DB: INSERT lancamento
        L->>DB: INSERT outbox_event
        DB-->>L: commit
    end
    L-->>C: 201 Created
    note over C,L: O cliente ja foi respondido.<br/>O consolidado ainda nem sabe do lancamento.

    R->>DB: SELECT pendentes FOR UPDATE SKIP LOCKED
    R->>K: publica (key = merchantId)
    K-->>R: ack (acks=all)
    R->>DB: UPDATE publicado_em

    K->>S: entrega do evento
    rect rgb(232, 240, 254)
        note over S,DC: UMA transacao
        S->>DC: INSERT evento_processado ON CONFLICT DO NOTHING
        DC-->>S: 1 linha (evento novo)
        S->>DC: UPSERT saldo_diario (soma incremental)
    end
    S->>S: invalida cache do dia
```

**O ponto que importa:** o `201` sai no passo 9, antes de qualquer contato com o Kafka.
A disponibilidade da escrita nao depende do broker nem do consolidado.

## 2. Consolidado fora do ar

```mermaid
sequenceDiagram
    autonumber
    participant C as Comerciante
    participant L as ms-lancamentos
    participant DB as PostgreSQL
    participant R as Outbox Relay
    participant K as Kafka
    participant S as ms-consolidado

    note over S: INDISPONIVEL

    C->>L: POST /lancamentos
    L->>DB: INSERT lancamento + outbox
    L-->>C: 201 Created ✅
    note over C,L: Requisito atendido:<br/>a escrita nao degrada

    R->>K: publica normalmente
    note over K: eventos acumulam<br/>com a retencao do topico

    note over S: volta ao ar
    K->>S: entrega o acumulado
    S->>S: processa em ordem por merchantId
    note over S: convergencia, sem perda
```

Se o **Kafka** tambem cair, os eventos ficam pendentes na tabela `outbox_event` e o relay
reenvia a cada ciclo. A escrita segue aceitando normalmente; o que cresce e o lag, nao o
numero de erros.

## 3. Estorno

```mermaid
sequenceDiagram
    autonumber
    participant B as Back-office
    participant L as ms-lancamentos
    participant DB as PostgreSQL
    participant S as ms-consolidado

    B->>L: POST /lancamentos/{id}/estorno
    L->>DB: carrega o original
    L->>L: valida (nao e estorno de estorno)
    rect rgb(232, 240, 254)
        L->>DB: INSERT contra-lancamento<br/>tipo invertido, MESMA data de competencia
        L->>DB: INSERT outbox_event (LancamentoEstornado)
    end
    L-->>B: 201 Created
    DB-->>S: evento, via relay e Kafka
    S->>S: aplica o contra-lancamento
    note over S: o saldo do DIA ORIGINAL volta ao valor correto,<br/>nao o do dia em que o estorno foi pedido
```

O original nunca e alterado nem removido. Auditoria preservada, replay continua valido.

## 4. Reprocessamento (rebuild do read model)

```mermaid
sequenceDiagram
    autonumber
    participant A as Admin
    participant S as ms-consolidado
    participant DC as PostgreSQL (consolidado)
    participant L as ms-lancamentos

    A->>S: POST /consolidado/reprocessamentos<br/>{merchantId, inicio, fim}
    S->>S: @ConcurrencyLimit(1) — so um rebuild por vez
    S->>DC: DELETE saldos do periodo
    loop paginas de 500
        S->>L: GET /internal/v1/lancamentos (token propagado)
        L-->>S: pagina de lancamentos
        S->>DC: aplica o lote (1 transacao por pagina)
    end
    S->>S: limpa o cache
    S-->>A: 202 Accepted + relatorio
```

Existe porque o consolidado e **descartavel**: toda divergencia e recuperavel sem tocar na
fonte da verdade. Essa e a contrapartida que torna a consistencia eventual aceitavel.
