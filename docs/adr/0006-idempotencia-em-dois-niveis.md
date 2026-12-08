# ADR-0006 — Idempotencia no cliente e no consumidor

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

Duas fontes independentes de duplicacao, com causas diferentes:

1. **O cliente repete a requisicao.** Timeout de rede, botao clicado duas vezes, retry
   automatico. O lancamento pode ter sido gravado, e o cliente nao sabe.
2. **O broker reentrega a mensagem.** Entrega at-least-once: rebalance de consumidores,
   falha antes do commit de offset, replay deliberado.

Num sistema de dinheiro, cada duplicacao e um valor errado no saldo do comerciante.

## Decisao

Idempotencia em **dois niveis independentes**, cada um com sua chave:

| Nivel | Chave | Mecanismo |
|---|---|---|
| API de escrita | header `Idempotency-Key` (gerado pelo cliente) | indice unico `(merchant_id, idempotency_key)` |
| Consumidor de eventos | `eventId` (gerado pelo produtor) | `INSERT ... ON CONFLICT DO NOTHING` em `evento_processado` |

A API devolve **201** quando cria e **200** quando reconhece uma repeticao, sempre com o
mesmo corpo. O cliente nao precisa distinguir os casos.

## Por que a constraint, e nao so a checagem na aplicacao

Verificar "ja existe?" antes de inserir resolve o caso comum e falha no caso concorrente:
duas requisicoes podem passar juntas pela verificacao. A constraint unica e o unico
arbitro confiavel.

Isso tem uma consequencia estrutural: quando a transacao perdedora falha, ela precisa
**reler** o registro vencedor — e o Postgres recusa qualquer comando depois do erro dentro
da mesma transacao. Por isso `LancamentoService` (orquestracao) fica fora da fronteira
transacional e `EscritaLancamentoService` fica dentro. Nao e preferencia de camadas; e o
que faz a idempotencia funcionar sob concorrencia.

## Alternativas consideradas

### Exactly-once semantics do Kafka (transacoes)
Vale entre topicos Kafka, nao entre Kafka e um banco externo. Nao resolve o problema real
e traz custo de throughput.

### Deduplicar por hash do payload
Dois lancamentos legitimos de mesmo valor, mesmo dia e mesma categoria sao indistinguiveis
por hash — o sistema apagaria uma venda de verdade.

### Confiar no `lancamentoId` em vez do `eventId`
Falharia no estorno e em qualquer evento futuro que se refira ao mesmo lancamento mais de
uma vez. `eventId` identifica a ocorrencia, que e o que precisa ser deduplicado.

## Consequencias

**Positivas**
- Retry do cliente e reentrega do broker sao seguros por construcao.
- As garantias ficam no banco, verificadas por teste de integracao com Postgres real.

**Negativas**
- `Idempotency-Key` e obrigatorio: a API e mais exigente com o cliente.
- `evento_processado` cresce e precisa de expurgo — nunca antes da retencao do topico,
  sob pena de reabrir a janela de duplicacao.
- Uma escrita a mais por evento consumido.
