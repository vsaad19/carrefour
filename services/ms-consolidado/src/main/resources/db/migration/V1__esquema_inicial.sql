-- Read model do consolidado diario.
-- Pode ser truncado e reconstruido a partir do livro de lancamentos: nenhum dado
-- exclusivo vive aqui, o que torna divergencia um problema operacional e nao uma perda.
create table saldo_diario (
    merchant_id      uuid         not null,
    data_competencia date         not null,
    total_creditos   numeric(19,4) not null default 0,
    total_debitos    numeric(19,4) not null default 0,
    saldo            numeric(19,4) not null default 0,
    qtd_lancamentos  bigint       not null default 0,
    moeda            varchar(3)   not null default 'BRL',
    atualizado_em    timestamp(6) with time zone not null,
    primary key (merchant_id, data_competencia)
);

-- Consulta de serie por periodo (segundo acesso mais frequente depois do dia unico).
create index ix_saldo_diario_data on saldo_diario (data_competencia);

-- Deduplicacao do consumidor: a entrega do Kafka e at-least-once.
create table evento_processado (
    event_id      uuid not null primary key,
    lancamento_id uuid not null,
    processado_em timestamp(6) with time zone not null
);

-- Suporta o expurgo periodico da tabela de deduplicacao.
create index ix_evento_processado_data on evento_processado (processado_em);
