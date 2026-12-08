-- Livro de lancamentos: append-only. Nao ha UPDATE nem DELETE de lancamento;
-- correcao se faz por contra-lancamento (estorno), preservando auditoria e permitindo replay.
create table lancamento (
    id               uuid         primary key,
    merchant_id      uuid         not null,
    tipo             varchar(10)  not null,
    valor            numeric(19,4) not null,
    moeda            varchar(3)   not null,
    data_competencia date         not null,
    descricao        varchar(255),
    categoria        varchar(60),
    idempotency_key  varchar(120) not null,
    estorno_de       uuid,
    criado_em        timestamp(6) with time zone not null,
    criado_por       varchar(120),
    constraint ck_lancamento_valor_positivo check (valor > 0),
    constraint ck_lancamento_tipo check (tipo in ('CREDITO', 'DEBITO')),
    constraint fk_lancamento_estorno foreign key (estorno_de) references lancamento (id)
);

-- Idempotencia: a constraint unica e o arbitro final quando duas requisicoes
-- com a mesma chave chegam ao mesmo tempo.
create unique index ux_lancamento_idempotencia on lancamento (merchant_id, idempotency_key);

-- Um lancamento so pode ser estornado uma vez.
create unique index ux_lancamento_estorno_unico on lancamento (merchant_id, estorno_de)
    where estorno_de is not null;

-- Atende a consulta de extrato por periodo, que e o acesso dominante.
create index ix_lancamento_merchant_data on lancamento (merchant_id, data_competencia desc);

-- Atende o backfill de reconstrucao do consolidado.
create index ix_lancamento_data_criacao on lancamento (data_competencia, criado_em);

-- Outbox transacional: evento gravado junto com o lancamento, publicado depois pelo relay.
create table outbox_event (
    id             uuid         primary key,
    agregado_tipo  varchar(60)  not null,
    agregado_id    uuid         not null,
    tipo_evento    varchar(60)  not null,
    chave_particao varchar(60)  not null,
    payload        text         not null,
    ocorrido_em    timestamp(6) with time zone not null,
    publicado_em   timestamp(6) with time zone,
    tentativas     integer      not null default 0,
    ultimo_erro    varchar(500)
);

-- Indice parcial: a fila de pendentes fica pequena mesmo com a tabela historica grande.
create index ix_outbox_pendentes on outbox_event (ocorrido_em) where publicado_em is null;

create table fechamento_diario (
    merchant_id      uuid        not null,
    data_competencia date        not null,
    fechado_em       timestamp(6) with time zone not null,
    fechado_por      varchar(120),
    primary key (merchant_id, data_competencia)
);
