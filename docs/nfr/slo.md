# SLOs, SLIs e error budget

Metas derivadas diretamente do enunciado. Nenhum numero aqui e arbitrario: cada um aponta
para uma frase do requisito ou para a conta de dimensionamento.

## Service Level Objectives

| Servico | SLI | SLO | Origem |
|---|---|---|---|
| ms-lancamentos | disponibilidade (nao-5xx / total) | **99,9%** | "nao deve ficar indisponivel" |
| ms-lancamentos | latencia p95 do POST | **≤ 300 ms** | experiencia de registro |
| ms-lancamentos | durabilidade do lancamento aceito | **100%** | e dinheiro |
| ms-consolidado | disponibilidade | **≥ 95% exigido / 99,5% alvo** | "no maximo 5% de perda" |
| ms-consolidado | latencia p95 do GET | **≤ 200 ms** | base do dimensionamento |
| ms-consolidado | throughput sustentado | **≥ 50 req/s** | "50 requisicoes por segundo" |
| Pipeline de eventos | lag p95 registro → consolidado | **≤ 5 s** | compromisso da consistencia eventual (ADR-0004) |

## Error budget

| Servico | SLO | Orcamento mensal de indisponibilidade |
|---|---|---|
| ms-lancamentos | 99,9% | 43 min |
| ms-consolidado (exigido) | 95% | 36 h |
| ms-consolidado (alvo interno) | 99,5% | 3 h 39 min |

A diferenca entre o exigido e o alvo e deliberada: operar colado no limite contratual nao
deixa espaco para deploy, incidente e degradacao simultaneos. A margem de 10x e o que torna
o compromisso de 95% crivel.

**Politica de consumo:** gasto acima de 50% do orcamento em um mes congela mudancas nao
essenciais no servico ate o fim do periodo.

## SLIs e como sao medidos

```promql
# Disponibilidade
sum(rate(http_server_requests_seconds_count{application="$svc",status!~"5.."}[5m]))
/ sum(rate(http_server_requests_seconds_count{application="$svc"}[5m]))

# Latencia p95
histogram_quantile(0.95,
  sum(rate(http_server_requests_seconds_bucket{application="$svc"}[5m])) by (le))

# Lag do pipeline (metrica de negocio, nao de infra)
histogram_quantile(0.95, sum(rate(consolidado_lag_evento_seconds_bucket[5m])) by (le))

# Saude da outbox: crescendo = eventos nao estao chegando ao Kafka
outbox_eventos_pendentes
```

## Metricas de negocio expostas

| Metrica | O que revela |
|---|---|
| `lancamentos_registrados_total` | volume real de escrita |
| `lancamentos_duplicados_total` | quanto a idempotencia esta segurando (retry de cliente) |
| `outbox_eventos_pendentes` | **o alarme mais importante**: fila parada = consolidado congelando |
| `outbox_eventos_publicados_total` / `_falhas_total` | saude do relay |
| `consolidado_eventos_aplicados_total` | throughput de consumo |
| `consolidado_eventos_duplicados_total` | quanta reentrega o broker esta fazendo |
| `consolidado_eventos_invalidos_total` | **qualquer valor > 0 indica quebra de contrato** |
| `consolidado_lag_evento` | defasagem real percebida pelo comerciante |

## Alertas

Definidos em [deploy/observability/alertas.yml](../../deploy/observability/alertas.yml).

| Alerta | Condicao | Severidade | O que fazer |
|---|---|---|---|
| `LancamentosIndisponivel` | erro > 0,1% por 5 min | critical | acionar plantao; a escrita e insubstituivel |
| `ConsolidadoPerdaAcimaDoTolerado` | erro > 5% por 5 min | critical | requisito contratual estourado |
| `OutboxAcumulando` | pendentes > 1000 por 5 min | warning | checar Kafka; a escrita segue ok |
| `LagDoConsolidadoAlto` | p95 > 5 s por 10 min | warning | checar consumidores e particoes |
| `LatenciaDeLeituraAlta` | p95 > 200 ms por 10 min | warning | checar cache e banco |

## O que cada falha causa (e o que nao causa)

| Componente fora do ar | Escrita de lancamento | Leitura do consolidado |
|---|---|---|
| ms-consolidado | **ok** | indisponivel |
| Kafka | **ok** (eventos acumulam na outbox) | serve dados defasados |
| Redis | ok | ok, com latencia maior |
| Postgres do consolidado | **ok** | indisponivel |
| Postgres de lancamentos | indisponivel | **ok** (read model proprio) |
| ms-lancamentos | indisponivel | **ok** |

A primeira linha e o requisito do enunciado. As demais mostram que o isolamento vale nos
dois sentidos — nenhum dos dois servicos derruba o outro.

## Verificacao

Os numeros medidos na execucao de referencia — 50 req/s sustentados com 0% de perda,
p95 de 5,63 ms e lag p95 de 0,63 s — estao em
[docs/nfr/teste-carga.md](teste-carga.md).
