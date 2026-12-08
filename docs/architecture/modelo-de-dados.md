# Modelo de dados

Dois bancos, um por bounded context. Nenhum dos servicos acessa as tabelas do outro.

```mermaid
erDiagram
    LANCAMENTO {
        uuid id PK
        uuid merchant_id
        varchar tipo "CREDITO | DEBITO"
        numeric valor "19,4 — sempre positivo"
        varchar moeda "ISO-4217"
        date data_competencia
        varchar descricao
        varchar categoria
        varchar idempotency_key "unico com merchant_id"
        uuid estorno_de FK "aponta para o original"
        timestamptz criado_em
        varchar criado_por
    }

    OUTBOX_EVENT {
        uuid id PK
        varchar agregado_tipo
        uuid agregado_id
        varchar tipo_evento
        varchar chave_particao "merchantId"
        text payload "JSON do evento"
        timestamptz ocorrido_em
        timestamptz publicado_em "null = pendente"
        int tentativas
        varchar ultimo_erro
    }

    FECHAMENTO_DIARIO {
        uuid merchant_id PK
        date data_competencia PK
        timestamptz fechado_em
        varchar fechado_por
    }

    SALDO_DIARIO {
        uuid merchant_id PK
        date data_competencia PK
        numeric total_creditos
        numeric total_debitos
        numeric saldo
        bigint qtd_lancamentos
        varchar moeda
        timestamptz atualizado_em "exposto como asOf"
    }

    EVENTO_PROCESSADO {
        uuid event_id PK
        uuid lancamento_id
        timestamptz processado_em
    }

    LANCAMENTO ||--o| LANCAMENTO : "estorno_de"
    LANCAMENTO ||--o{ OUTBOX_EVENT : "gera na mesma transacao"
```

## Decisoes de modelagem

**`numeric(19,4)`, nunca `double`.** Ponto flutuante binario nao representa `0,1` exatamente;
somado milhares de vezes, o saldo diverge de centavos. Em Java o espelho disso e `BigDecimal`.
Valor monetario em `double` e, sozinho, motivo de reprovacao num sistema financeiro.

**Valor sempre positivo + coluna `tipo`.** Guardar debito como negativo parece mais simples,
mas abre espaco para "credito negativo" e torna os totais de entrada e saida ambiguos.
O sinal e derivado (`TipoLancamento.aplicarSinal`), nao armazenado.

**`data_competencia` e `date`, nao `timestamp`.** O fluxo de caixa diario e um conceito do
fuso do comerciante. Separar competencia (date) de registro (`criado_em` em timestamptz)
evita que um lancamento das 23h caia no dia seguinte por causa de UTC.

**Indice unico parcial em `(merchant_id, estorno_de)`.** Garante no banco que um lancamento
so e estornado uma vez — nao depende da checagem na aplicacao, que e vulneravel a corrida.

**Indice parcial `where publicado_em is null` na outbox.** A fila de pendentes continua
pequena mesmo quando a tabela historica tem milhoes de linhas.

**`saldo` e redundante** (`total_creditos - total_debitos`). E denormalizacao proposital:
o caminho de leitura e o que precisa ser rapido, e o campo e mantido pelo mesmo upsert atomico.

**`evento_processado` cresce para sempre** se nao houver expurgo. Ha um `expurgarAnterioresA`
no repositorio; em producao ele vira um job diario que remove o que e mais antigo que a
retencao do topico (sete dias) — antes disso, apagar abriria janela para duplicacao.
