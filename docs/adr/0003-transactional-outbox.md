# ADR-0003 — Transactional Outbox com relay no proprio servico

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

Com eventos decididos (ADR-0002), aparece o problema classico: a escrita precisa gravar o
lancamento no banco **e** publicar o evento. Sao dois sistemas, e nao existe transacao
distribuida entre Postgres e Kafka.

Se a aplicacao gravar e depois publicar, uma falha entre as duas operacoes deixa o
lancamento no livro sem evento. O consolidado fica permanentemente errado — e ninguem
descobre ate alguem conferir o saldo na mao. E o pior tipo de bug: silencioso e sobre dinheiro.

## Decisao

**Transactional Outbox.** O evento e gravado na tabela `outbox_event` dentro da mesma
transacao do lancamento. Um relay (`@Scheduled` no proprio servico) le os pendentes com
`SELECT ... FOR UPDATE SKIP LOCKED`, publica no Kafka e marca como publicado.

## Alternativas consideradas

### Dual-write (gravar no banco e publicar logo em seguida)
Simples e errado. Qualquer falha entre as duas operacoes — crash, timeout, deploy — gera
divergencia permanente. Nao ha retry do lado do cliente que conserte isso.

### Publicar no commit (`@TransactionalEventListener(AFTER_COMMIT)`)
Reduz a janela, nao a elimina: se o processo morrer entre o commit e o `send`, o evento
desaparece. A janela fica pequena o bastante para nao aparecer em teste e grande o
bastante para aparecer em producao.

### Transacao Kafka + JDBC (`ChainedKafkaTransactionManager`)
Nao e atomicidade real, e commit em duas fases com as mesmas janelas de falha, com custo
alto de complexidade e throughput.

### Debezium / CDC lendo o WAL
Tecnicamente superior: desacopla a publicacao do processo da aplicacao e elimina o polling.
Descartada **nesta fase** por acrescentar Kafka Connect e um operador a mais ao ambiente —
custo desproporcional para a carga atual. O desenho foi feito para permitir a troca: basta
apontar o Debezium para `outbox_event` e desligar o relay, sem mudar produtor nem consumidor.

## Consequencias

**Positivas**
- Nunca existe lancamento sem evento. A garantia e do banco, nao do codigo.
- Kafka fora do ar nao afeta a escrita: os eventos ficam pendentes e saem depois.
- `SKIP LOCKED` permite varias replicas do relay em paralelo sem publicar em duplicidade.
- A tabela `outbox_event` e, de graca, uma trilha de auditoria da publicacao.

**Negativas**
- Latencia adicional de ate um ciclo de polling (500 ms por padrao).
- Entrega at-least-once: o relay pode publicar e falhar antes de marcar. Tratado no
  consumidor (ADR-0006).
- A tabela cresce indefinidamente sem expurgo — precisa de job de limpeza do que ja foi publicado.
- Uma consulta a mais no banco a cada ciclo (mitigada pelo indice parcial).

## Monitoramento obrigatorio

A metrica `outbox_eventos_pendentes` com alerta acima de 1000 por 5 minutos. Outbox
crescendo e o sintoma inequivoco de que o Kafka esta inacessivel.
