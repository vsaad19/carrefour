# Exemplos do contrato v1

`additionalProperties: true` e proposital: o consumidor e um *tolerant reader* e ignora
campos que ainda nao conhece, para que o produtor possa evoluir sem deploy coordenado
(ADR-0007).

## LancamentoRegistrado

```json
{
  "eventId": "7c2f2d3e-0000-4000-8000-000000000001",
  "eventType": "LancamentoRegistrado",
  "schemaVersion": 1,
  "occurredAt": "2026-12-07T13:45:30.123456Z",
  "merchantId": "11111111-1111-1111-1111-111111111111",
  "lancamentoId": "7c2f2d3e-0000-4000-8000-000000000002",
  "tipo": "CREDITO",
  "valor": 1234.5600,
  "moeda": "BRL",
  "dataCompetencia": "2026-12-07",
  "categoria": "VENDA_CARTAO"
}
```

## LancamentoEstornado

Repare em `dataCompetencia`: e a do lancamento original, nao a do dia em que o estorno foi
pedido. E o que faz o saldo do dia afetado voltar ao valor correto.

```json
{
  "eventId": "7c2f2d3e-0000-4000-8000-000000000003",
  "eventType": "LancamentoEstornado",
  "schemaVersion": 1,
  "occurredAt": "2026-12-09T09:12:00Z",
  "merchantId": "11111111-1111-1111-1111-111111111111",
  "lancamentoId": "7c2f2d3e-0000-4000-8000-000000000004",
  "tipo": "DEBITO",
  "valor": 1234.5600,
  "moeda": "BRL",
  "dataCompetencia": "2026-12-07",
  "categoria": "VENDA_CARTAO",
  "estornoDe": "7c2f2d3e-0000-4000-8000-000000000002"
}
```

## Cabecalhos Kafka

| Cabecalho | Valor | Uso |
|---|---|---|
| (key) | `merchantId` | particionamento e ordem por comerciante |
| `eventType` | `LancamentoRegistrado` \| `LancamentoEstornado` | roteamento sem desserializar o corpo |
| `schemaVersion` | `1` | convivencia de versoes durante uma migracao |
| `outboxId` | UUID da linha da outbox | correlacao do evento com a trilha de publicacao |

## Onde o contrato e verificado

| Lado | Teste |
|---|---|
| Produtor | `services/ms-lancamentos/.../application/EventoLancamentoV1Test.java` |
| Consumidor | `services/ms-consolidado/.../application/EventoLancamentoV1Test.java` |
