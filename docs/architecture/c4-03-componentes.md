# C4 — Nivel 3: Componentes

## ms-lancamentos

```mermaid
flowchart TB
    subgraph api["api — borda HTTP"]
        LC["LancamentoController<br/>@RolesAllowed via @PreAuthorize"]
        FC["FechamentoController"]
        RC["ReprocessamentoController<br/><i>/internal, papel de servico</i>"]
        TE["TratadorDeErros<br/>RFC 7807"]
    end

    subgraph app["application — casos de uso"]
        LS["LancamentoService<br/><i>orquestra, FORA da transacao</i>"]
        ELS["EscritaLancamentoService<br/><i>fronteira transacional</i>"]
        PE["PublicadorDeEventos"]
        EV["EventoLancamentoV1<br/><i>contrato publicado</i>"]
    end

    subgraph dom["domain — regras"]
        LAN["Lancamento<br/><i>agregado raiz, imutavel</i>"]
        TIPO["TipoLancamento"]
        FD["FechamentoDiario"]
        OE["OutboxEvent"]
    end

    subgraph infra["infrastructure"]
        REPO["LancamentoRepository<br/>OutboxEventRepository"]
        RELAY["OutboxRelay<br/>@Scheduled"]
        SEC["SecurityConfig<br/>MerchantAutenticado"]
    end

    LC --> LS
    FC --> LS
    RC --> LS
    LS --> ELS
    LS -.->|"relê numa transacao nova<br/>em caso de corrida"| REPO
    ELS --> LAN
    ELS --> REPO
    ELS --> PE
    PE --> EV
    PE --> OE
    RELAY --> REPO
    LC --> SEC
```

### Por que `LancamentoService` fica fora da transacao

Duas requisicoes com a mesma `Idempotency-Key` podem passar juntas pela verificacao
inicial. A constraint unica no banco decide o vencedor; a perdedora recebe
`DataIntegrityViolationException` e precisa **reler** o registro vencedor para devolver
a mesma resposta ao cliente.

Dentro da transacao abortada essa releitura e impossivel — o Postgres recusa qualquer
comando depois do erro. Por isso a orquestracao vive fora da fronteira transacional e a
escrita vive dentro dela. Nao e preciosismo de camadas: e a unica forma de a idempotencia
funcionar sob concorrencia real.

## ms-consolidado

```mermaid
flowchart TB
    subgraph api["api"]
        CC["ConsolidadoController<br/>GET /consolidado"]
        RPC["ReprocessamentoController<br/><i>papel de admin</i>"]
        TE2["TratadorDeErros<br/>429 no bulkhead, 503 na dependencia"]
    end

    subgraph app["application"]
        CS["ConsolidacaoService<br/><i>@Transactional + @CacheEvict</i>"]
        CQ["ConsultaConsolidadoService<br/><i>@Cacheable + @ConcurrencyLimit</i>"]
        RS["ReprocessamentoService<br/><i>@ConcurrencyLimit(1)</i>"]
        ECS["EscritaConsolidadoService"]
        EVC["EventoLancamentoV1<br/><i>tolerant reader</i>"]
    end

    subgraph dom["domain"]
        SD["SaldoDiario<br/><i>read model</i>"]
        EP["EventoProcessado<br/><i>deduplicacao</i>"]
    end

    subgraph infra["infrastructure"]
        LST["LancamentoEventListener<br/>@KafkaListener"]
        KC["KafkaConsumerConfig<br/>backoff + DLT"]
        REPO2["SaldoDiarioRepository<br/>EventoProcessadoRepository"]
        CACHE["CacheConfig<br/><i>CacheErrorHandler</i>"]
        CLI["LancamentosClient<br/>@Retryable"]
    end

    LST --> EVC
    LST --> CS
    CS --> EP
    CS --> REPO2
    CS -.->|invalida| CACHE
    CC --> CQ
    CQ --> CACHE
    CQ --> REPO2
    RPC --> RS
    RS --> CLI
    RS --> ECS
    ECS --> REPO2
    REPO2 --> SD
    KC -.-> LST
```

### Onde cada padrao de resiliencia age

| Padrao | Componente | O que evita |
|---|---|---|
| Idempotent consumer | `ConsolidacaoService` + `EventoProcessado` | Saldo inflado por reentrega do Kafka |
| Upsert atomico | `SaldoDiarioRepository.aplicar` | Lost update entre consumidores concorrentes |
| Bulkhead (`@ConcurrencyLimit`) | `ConsultaConsolidadoService` | Avalanche esgotar o pool e derrubar o servico |
| Cache com `CacheErrorHandler` | `CacheConfig` | Redis fora do ar virar erro 500 |
| Retry com backoff + DLT | `KafkaConsumerConfig` | Mensagem envenenada travar a particao |
| Retry no cliente HTTP | `LancamentosClient` | Rebuild longo morrer num soluco de rede |
| Serializacao do rebuild | `ReprocessamentoService` | Dois rebuilds somarem o periodo em dobro |
