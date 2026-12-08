# Estimativa de custos e licenciamento

Atende ao requisito diferencial "Estimativa de custos com infraestrutura e licencas".

Premissas: AWS, regiao sa-east-1, carga do enunciado (50 req/s de pico no consolidado,
volume de escrita proporcional), ambiente produtivo com alta disponibilidade em 3 AZs.
Precos de referencia on-demand, dezembro/2026, sem contrato de desconto.

## Producao — arquitetura alvo (containers em EKS)

| Item | Dimensionamento | USD/mes |
|---|---|---:|
| EKS — control plane | 1 cluster | 73 |
| EC2 — nodes | 3 × t4g.medium (Graviton, spot nos nao-criticos) | 95 |
| RDS PostgreSQL — lancamentos | db.t4g.small Multi-AZ, 50 GB gp3 | 125 |
| RDS PostgreSQL — consolidado | db.t4g.small Multi-AZ, 50 GB gp3 | 125 |
| MSK — Kafka | 2 × kafka.t3.small, 100 GB | 145 |
| ElastiCache — Redis | cache.t4g.micro, 1 replica | 32 |
| ALB | 1, ~15 LCU | 28 |
| CloudWatch Logs | ~20 GB/mes | 12 |
| Amazon Managed Prometheus/Grafana | metricas + 5 usuarios | 45 |
| Secrets Manager | 4 segredos | 2 |
| ECR | 10 GB | 1 |
| Transferencia de dados | ~100 GB saida | 9 |
| **Total** | | **≈ 692** |

### Reducoes imediatas disponiveis

| Acao | Economia | Contrapartida |
|---|---|---:|
| Savings Plans 1 ano (compute) | −30% em EC2/EKS | compromisso de 12 meses |
| RDS Reserved 1 ano | −35% em RDS | compromisso de 12 meses |
| Single-AZ em homologacao | −50% no RDS do ambiente | sem HA fora de producao |
| Kafka auto-gerenciado em EC2 | −60 USD | custo operacional do time |
| **Producao com reservas** | | **≈ 480** |

## Alternativa serverless

Dimensionada para a mesma carga. Vale a comparacao porque, nesse volume, a diferenca
e grande o bastante para mudar a decisao de arquitetura.

| Item | Dimensionamento | USD/mes |
|---|---|---:|
| Lambda | ~130 M invocacoes/mes, 512 MB, 150 ms | 42 |
| API Gateway HTTP | 130 M requisicoes | 130 |
| DynamoDB | on-demand, ~5 GB | 35 |
| EventBridge / SQS FIFO | ~130 M eventos | 65 |
| CloudWatch | — | 15 |
| **Total** | | **≈ 287** |

Mais barato em infraestrutura e bem mais barato em operacao — nao ha cluster para manter.
Nao foi escolhido como alvo por tres motivos: cold start no caminho de escrita (que tem o
SLO mais rigoroso), menor controle de latencia de cauda, e lock-in mais profundo
(DynamoDB e EventBridge nao tem equivalente trivial fora da AWS). A decisao esta em
[ADR-0001](../adr/0001-dois-servicos-em-vez-de-monolito.md).

**Quando reavaliar:** se o volume ficar abaixo de ~20 req/s medios e o time de operacao
continuar pequeno, a conta muda a favor do serverless.

## Ambientes nao produtivos

| Ambiente | Configuracao | USD/mes |
|---|---|---:|
| Desenvolvimento | docker-compose na maquina | 0 |
| Homologacao | EKS compartilhado, RDS Single-AZ, MSK 1 broker | ~180 |
| CI | GitHub Actions, ~2.000 min/mes | ~16 |

## Licencas

| Componente | Licenca | Custo |
|---|---|---:|
| Java (Temurin / Corretto) | GPLv2+CPE | 0 |
| Spring Boot 4 / Spring Framework 7 | Apache 2.0 | 0 |
| PostgreSQL | PostgreSQL License | 0 |
| Apache Kafka | Apache 2.0 | 0 |
| Redis 7 | BSD-3 (versao anterior a mudanca de licenca) | 0 |
| Keycloak | Apache 2.0 | 0 |
| Prometheus / Grafana OSS | Apache 2.0 / AGPLv3 | 0 |
| Flyway Community | Apache 2.0 | 0 |
| Testcontainers, k6 | MIT / AGPLv3 | 0 |
| **Total de licencas** | | **0** |

Toda a stack e open source sem custo de licenciamento. Isso foi criterio de escolha, nao
coincidencia: evita negociacao de contrato para escalar e elimina auditoria de licenca.

**Atencao em dois pontos:** Redis mudou de licenca a partir da versao 7.4 (RSALv2/SSPL) —
por isso a fixacao em `redis:7-alpine`; a alternativa drop-in e o Valkey (BSD). E Grafana
e AGPLv3, o que e irrelevante para uso interno mas relevante se o produto for redistribuido.

## Custo por transacao

```
Volume estimado .......... 130 M requisicoes/mes
Custo de producao ........ USD 692/mes (sem reservas)
Custo por 1.000 req ...... USD 0,0053
```

Com reservas, cai para ~USD 0,0037 por mil requisicoes.

## O que mais pesa e o que fazer com isso

1. **RDS Multi-AZ nos dois bancos (250 USD, 36%)** — e o preco do requisito de
   disponibilidade. Reduzir so faz sentido fora de producao.
2. **MSK (145 USD, 21%)** — autogerenciado custa menos em nuvem e mais em pessoas; a
   troca nao compensa com um time pequeno.
3. **EKS + nodes (168 USD, 24%)** — diluido assim que outros servicos usarem o cluster.

A conta so fica dominada pelos bancos e pelo broker porque a aplicacao em si e barata:
o dimensionamento (2–3 replicas) sai direto da conta de concorrencia em
[docs/requisitos.md](../requisitos.md).
