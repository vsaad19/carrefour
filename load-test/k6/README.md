# Testes de carga

Provam o requisito nao funcional do enunciado: **50 req/s no consolidado com no maximo 5% de perda**.

## Preparacao

```bash
make up
export TOKEN=$(make -s token)
```

Gere massa antes de medir leitura — banco vazio mede o cache, nao o sistema:

```bash
k6 run -e TOKEN=$TOKEN -e BASE_URL=http://localhost:8081 load-test/k6/lancamentos-escrita.js
```

## Execucao

```bash
k6 run -e TOKEN=$TOKEN -e BASE_URL=http://localhost:8082 load-test/k6/consolidado-pico.js
```

## Criterios de aprovacao

| Metrica | Limite | Origem |
|---|---|---|
| `http_req_failed` | < 5% | requisito explicito do enunciado |
| `requisicoes_perdidas` | < 0,5% | alvo interno, 10x melhor que o exigido |
| `http_req_duration p(95)` | < 200 ms | SLO de latencia (docs/nfr/slo.md) |
| `http_req_duration p(99)` | < 500 ms | SLO de latencia |

O resultado da execucao de referencia esta em [docs/nfr/teste-carga.md](../../docs/nfr/teste-carga.md).
