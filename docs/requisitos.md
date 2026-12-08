# Requisitos refinados

O enunciado traz duas linhas de requisito funcional e tres de nao funcional. Este
documento e o refinamento pedido em "Refinamento do levantamento de requisitos funcionais
e nao funcionais".

## Requisitos funcionais

### Contexto Lancamentos

| ID | Requisito | Criterio de aceite | Onde esta verificado |
|---|---|---|---|
| RF01 | Registrar credito ou debito | Valor > 0, moeda ISO-4217, data de competencia nao futura; retorna 201 com o id | `LancamentoTest`, `LancamentoApiIT.registraEGravaOutbox` |
| RF02 | Garantir idempotencia no registro | `Idempotency-Key` obrigatoria; repetir devolve 200 com o mesmo lancamento e nao gera segundo evento | `LancamentoApiIT.idempotencia` |
| RF03 | Consultar lancamentos por periodo | Paginado, restrito ao comerciante do token | `LancamentoApiIT.isolamentoMultiTenant` |
| RF04 | Estornar lancamento | Gera contra-lancamento de tipo invertido na **mesma data de competencia**; o original permanece intacto; estornar duas vezes devolve o mesmo estorno | `LancamentoApiIT.estorno`, `LancamentoTest.estornoMantemDataDeCompetencia` |
| RF05 | Impedir lancamento em dia fechado | Depois do fechamento, novo lancamento naquela data retorna 422 | `LancamentoApiIT.diaFechado` |
| RF06 | Publicar evento de dominio por lancamento | Evento gravado na mesma transacao e entregue ao topico | `OutboxRelayIT.eventoChegaNoKafka` |

### Contexto Consolidado

| ID | Requisito | Criterio de aceite | Onde esta verificado |
|---|---|---|---|
| RF07 | Consultar saldo consolidado de um dia | Retorna creditos, debitos, saldo, quantidade e `asOf` | `ConsolidacaoIT.apiDevolveSaldoComAsOf` |
| RF08 | Dia sem movimento retorna zero | 200 com saldo 0, nunca 404 | `ConsolidacaoIT.diaSemMovimento` |
| RF09 | Consultar serie de um periodo | Lista por dia + saldo acumulado | `ConsolidacaoIT.seriePorPeriodo` |
| RF10 | Consumir evento de forma idempotente | Reentrega do mesmo `eventId` nao altera o saldo | `ConsolidacaoIT.consumidorIdempotente` |
| RF11 | Aplicar estorno no dia original | O saldo do dia afetado volta ao valor anterior | `ConsolidacaoIT.estornoCompensaNoDiaOriginal` |
| RF12 | Reconstruir o consolidado de um periodo | Apaga e recalcula a partir do livro; serializado | `ReprocessamentoService` |

### Transversais

| ID | Requisito | Criterio de aceite |
|---|---|---|
| RF13 | Autenticacao obrigatoria | Sem token, 401 em qualquer endpoint de negocio |
| RF14 | Autorizacao por papel | Papel insuficiente resulta em 403 |
| RF15 | Isolamento multi-tenant | `merchantId` vem **sempre** do token; nunca do path ou do corpo |
| RF16 | Rastreabilidade | `X-Correlation-Id` propagado da borda ao evento |

## Requisitos nao funcionais

O enunciado diz:

> O servico de controle de lancamento nao deve ficar indisponivel se o sistema de
> consolidado diario cair. Em dias de picos, o servico de consolidado diario recebe
> 50 requisicoes por segundo, com no maximo 5% de perda de requisicoes.

Traduzido em metas verificaveis:

| ID | Categoria | Meta | Como e verificado |
|---|---|---|---|
| RNF01 | Isolamento de falha | Consolidado fora do ar nao afeta a escrita | Desenho (ADR-0002) + `OutboxRelayIT` |
| RNF02 | Disponibilidade — lancamentos | 99,9% | `rate(http_server_requests{status=~"5.."})`; alerta em 0,1% |
| RNF03 | Disponibilidade — consolidado | ≥ 95% exigido; alvo interno 99,5% | mesma metrica; alerta em 5% |
| RNF04 | Throughput | 50 req/s sustentados no consolidado | `load-test/k6/consolidado-pico.js` |
| RNF05 | Latencia | p95 ≤ 200 ms (leitura), ≤ 300 ms (escrita) | histograma do Micrometer + thresholds do k6 |
| RNF06 | Perda de requisicoes | ≤ 5% | threshold `http_req_failed < 0.05` |
| RNF07 | Durabilidade | Zero perda de lancamento aceito | Outbox transacional (ADR-0003) |
| RNF08 | Consistencia | Eventual, lag p95 ≤ 5 s | metrica `consolidado_lag_evento` |
| RNF09 | Seguranca | OAuth2/JWT, TLS, isolamento por tenant | [docs/seguranca](seguranca/threat-model.md) |
| RNF10 | Observabilidade | Trace ponta a ponta, metricas de negocio | OpenTelemetry + Prometheus |
| RNF11 | Recuperabilidade | Read model reconstruivel sem tocar a fonte da verdade | `POST /consolidado/reprocessamentos` |
| RNF12 | Custo | Documentado e previsivel | [docs/custos](custos/estimativa.md) |

## Dimensionamento a partir dos numeros do enunciado

```
Pico de leitura ................ 50 req/s
Latencia alvo p95 .............. 200 ms
Concorrencia necessaria ........ 50 x 0,2 = 10 requisicoes simultaneas
Capacidade por replica ......... ~50 req/s (leitura majoritariamente cacheada)
Replicas minimas ............... 2 por capacidade; 3 para tolerar perda de uma AZ
Perda tolerada ................. 5%  => SLO 95%; alvo interno 99,5% (margem de erro de 10x)
```

50 req/s e carga baixa de proposito. O que o requisito realmente exige nao e capacidade
bruta — e **demonstrar que a conta foi feita** e que o sistema degrada de forma controlada
quando algo falha.

## Fora de escopo nesta entrega

Declarado explicitamente, para nao parecer esquecimento:

- Multi-moeda com conversao por taxa do dia (modelo ja carrega `moeda`).
- Conciliacao bancaria / Open Finance.
- Exportacao de relatorio em PDF/CSV.
- Fechamento automatico por agendamento (hoje e acionado por API).
- Portal web — a entrega e de API.
