# Teste de carga — resultado

Execucao de referencia do requisito nao funcional do enunciado:

> Em dias de picos, o servico de consolidado diario recebe **50 requisicoes por segundo**,
> com no maximo **5% de perda** de requisicoes.

## Ambiente da medicao

| Item | Valor |
|---|---|
| Data | 2026-12-07 |
| Infraestrutura | `deploy/docker-compose.yml` em um MacBook (Apple Silicon, Docker Desktop 27.5) |
| Topologia | 1 replica de cada servico, 1 broker Kafka, 1 Redis, 1 Postgres por servico |
| Gerador de carga | k6 (container `grafana/k6`), na mesma rede do compose |
| Massa previa | 3.001 lancamentos gerados pelo cenario de escrita |

Vale a ressalva: uma replica de cada servico num laptop nao e o ambiente produtivo descrito
em [deploy/k8s](../../deploy/k8s). A medicao serve para comprovar que a carga do enunciado
e atendida com folga mesmo na configuracao minima — em producao sao 3 replicas por servico.

## Cenario 1 — escrita (geracao de massa)

`load-test/k6/lancamentos-escrita.js` · 25 req/s por 2 minutos

```
checks_total ........... 3001  (100,00% sucesso)
http_reqs .............. 3001  25,01/s
http_req_failed ........ 0,00%  (0 de 3001)
http_req_duration ...... avg 6,37ms | med 5,35ms | p(90) 8,89ms | p(95) 11,27ms | max 104,67ms

THRESHOLDS
  ✓ http_req_duration p(95)<300   ->  11,27ms
  ✓ http_req_failed   rate<0.01   ->   0,00%
```

## Cenario 2 — pico de leitura (o requisito)

`load-test/k6/consolidado-pico.js` · **50 req/s constantes por 3 minutos**

```
checks_total ........... 27000  (100,00% sucesso — status, saldo e asOf)
http_reqs ..............  9000  49,997/s
http_req_failed ........ 0,00%  (0 de 9000)
requisicoes_perdidas ... 0,00%  (0 de 9000)
http_req_duration ...... avg 3,15ms | med 2,32ms | p(90) 4,34ms | p(95) 5,63ms | p(99) 14,03ms | max 248,9ms
vus .................... max 3 de 20 pre-alocados

THRESHOLDS
  ✓ http_req_duration    p(95)<200   ->   5,63ms
  ✓ http_req_duration    p(99)<500   ->  14,03ms
  ✓ http_req_failed      rate<0.05   ->   0,00%
  ✓ requisicoes_perdidas rate<0.005  ->   0,00%
```

## Resultado frente ao exigido

| Metrica | Exigido | Medido | Folga |
|---|---|---|---|
| Throughput | 50 req/s | **50,00 req/s** sustentados | atende |
| Perda de requisicoes | ≤ 5% | **0,00%** | margem total |
| Latencia p95 | (nao exigido; SLO interno 200 ms) | **5,63 ms** | 35x melhor |
| Latencia p99 | (SLO interno 500 ms) | **14,03 ms** | 35x melhor |

Apenas **3 dos 20 VUs** foram necessarios para sustentar os 50 req/s — ou seja, a
concorrencia real ficou abaixo dos 10 previstos no dimensionamento
([docs/requisitos.md](../requisitos.md)), porque a latencia medida foi muito menor que os
200 ms assumidos no calculo.

## Lag do pipeline, medido na mesma execucao

Metricas colhidas em `/actuator/prometheus` depois da carga de 3.002 lancamentos:

```
lancamentos_registrados_total ........... 3002
outbox_eventos_publicados_total ......... 3002
outbox_eventos_pendentes ................    0
outbox_eventos_falhas_total .............    0

consolidado_eventos_aplicados_total ..... 3002
consolidado_eventos_duplicados_total ....    0
consolidado_eventos_invalidos_total .....    0

consolidado_lag_evento_seconds  p50 ..... 0,398 s
consolidado_lag_evento_seconds  p95 ..... 0,633 s
consolidado_lag_evento_seconds  p99 ..... 0,700 s
consolidado_lag_evento_seconds  max ..... 0,738 s
```

Os numeros fecham: **3002 lancamentos → 3002 eventos publicados → 3002 eventos aplicados**,
sem perda e sem duplicacao. O SLO de consistencia eventual (lag p95 ≤ 5 s) foi cumprido
com **0,63 s**, quase 8x melhor que a meta.

O teste de fumaca ponta a ponta (`make smoke`) confirmou o mesmo comportamento de forma
observavel: o saldo consolidado refletiu um novo lancamento em **2 segundos**.

## O que esta medicao nao cobre

Dito explicitamente, para nao superestimar o resultado:

- **Nao ha teste de caos aqui.** Derrubar o ms-consolidado durante a escrita e medir a
  degradacao esta listado como proximo passo em
  [docs/futuro/evolucoes.md](../futuro/evolucoes.md).
- **Uma replica, nao tres.** A configuracao produtiva tem mais margem, mas tambem mais
  latencia de rede entre AZs.
- **Postgres em container local**, sem latencia de RDS Multi-AZ.
- **Volume de historico pequeno** (3 mil lancamentos). O efeito de milhoes de linhas sobre
  os indices nao foi medido — e o motivo pelo qual o particionamento temporal esta no roadmap.

## Como reproduzir

```bash
make up
export TOKEN=$(make -s token)
k6 run -e TOKEN=$TOKEN -e BASE_URL=http://localhost:8081 load-test/k6/lancamentos-escrita.js
k6 run -e TOKEN=$TOKEN -e BASE_URL=http://localhost:8082 load-test/k6/consolidado-pico.js
```

Sem k6 instalado, via container, na rede do compose:

```bash
docker run --rm --network fluxo-caixa_default -v "$PWD/load-test/k6:/scripts:ro" -e TOKEN="$TOKEN" -e BASE_URL=http://ms-consolidado:8082 grafana/k6:latest run /scripts/consolidado-pico.js
```

## Nota de interoperabilidade encontrada na medicao

Com o Prometheus 3.1 negociando o formato livremente, os dois alvos apareciam como `down`
com **HTTP 401** — sintoma enganoso, porque nao tinha nada a ver com autenticacao. O
cabecalho enviado pelo Prometheus traz o parametro `escaping` repetido:

```
Accept: ... text/plain;version=1.0.0;escaping=allow-utf-8;escaping=allow-utf-8;q=0.4 ...
```

O parser de `MediaType` do Spring rejeita esse cabecalho e a requisicao morre na cadeia de
filtros, antes do endpoint. A correcao esta em
[deploy/observability/prometheus.yml](../../deploy/observability/prometheus.yml): fixar
`scrape_protocols` em `OpenMetricsText1.0.0` e `PrometheusText0.0.4`, removendo o formato
problematico da negociacao. Depois disso os dois alvos ficam `up` e as cinco regras de
alerta carregam normalmente.
