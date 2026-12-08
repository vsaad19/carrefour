# ADR-0002 — Comunicacao assincrona por eventos (Kafka)

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

Decidido separar os dois servicos (ADR-0001), falta definir como o consolidado fica
sabendo dos lancamentos. A escolha aqui decide se o requisito de isolamento de falha
e cumprido ou apenas enunciado.

## Decisao

Comunicacao **assincrona, unidirecional, por eventos de dominio** publicados em um topico
Kafka `fluxo-caixa.lancamentos.v1`, particionado por `merchantId`.

## Alternativas consideradas

### ms-lancamentos chama o ms-consolidado via REST (sincrono)
Descartada de imediato: amarra a disponibilidade da escrita a do relatorio. Com o
consolidado fora do ar, ou o POST falha (violando o requisito) ou o evento se perde.
E a armadilha central do enunciado.

### ms-consolidado le a tabela de lancamentos (banco compartilhado)
Tentador por ser simples, e o erro mais comum nesse tipo de desafio. Acopla os dois
servicos pelo schema, faz a queda de um banco derrubar ambos, e transforma qualquer
migration numa negociacao entre times. Tambem nao escala: `SELECT SUM(...)` sobre o livro
inteiro degrada linearmente com o historico.

### RabbitMQ
Mais simples de operar e suficiente para o volume. Descartada por **nao ter replay nativo**:
a operacao `POST /reprocessamentos` depende de reconstruir o read model a partir do
historico, e no RabbitMQ a mensagem some depois do ack. Com Kafka, a retencao e o log
ordenado tornam o rebuild uma operacao de rotina.

### Change Data Capture direto no banco (Debezium sem evento de dominio)
Publicaria mudancas de tabela, nao eventos de negocio. O consumidor passaria a depender do
schema fisico do produtor — o mesmo acoplamento do banco compartilhado, so que por outro
caminho.

## Consequencias

**Positivas**
- O POST de lancamento nao toca o broker nem o consolidado: 201 imediato.
- Queda do consolidado vira **lag**, nao erro. A convergencia e automatica.
- Particao por `merchantId` garante ordem total por comerciante — a unica ordem necessaria.
- Retencao do topico habilita replay e auditoria.

**Negativas**
- Kafka e mais uma peca critica para operar e monitorar.
- Entrega at-least-once obriga consumidor idempotente (ADR-0006).
- Ordem e garantida por particao, nao globalmente — aceitavel porque nenhum calculo
  cruza comerciantes.
