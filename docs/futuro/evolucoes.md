# Evolucoes futuras

O enunciado pede explicitamente:

> Tambem sao bem vindas descricoes sobre o que voce gostaria de ter implementado ou
> evolucoes futuras para o sistema proposto.

Esta e a lista honesta: o que ficou de fora, por que, e o que eu faria a seguir.

## O que deixei de fora de proposito

| Item | Por que nao entrou | Quando entraria |
|---|---|---|
| **Schema Registry (Avro/Protobuf)** | Mais um servico critico para um topico com dois participantes | A partir do terceiro consumidor do evento |
| **Debezium/CDC no lugar do relay** | Kafka Connect + operador, custo desproporcional a carga | Quando o polling do relay aparecer como gargalo ou quando ja houver Connect no ambiente |
| **Circuit breaker completo (Resilience4j)** | `@Retryable` + `@ConcurrencyLimit` do Spring 7 cobrem o necessario hoje | Quando houver mais dependencias sincronas externas |
| **Event Sourcing formal no consolidado** | O livro de lancamentos ja e o event store; duplicar o conceito so traria snapshots | Se surgir necessidade de auditoria temporal do proprio read model |
| **Keycloak no docker-compose** | Tornaria o "rodar localmente" um processo de varios minutos | Ja esta previsto no profile `prod` via `issuer-uri` |
| **Service mesh (Istio/Linkerd)** | mTLS e politicas resolvidos hoje por NetworkPolicy + gateway | Quando a malha de servicos crescer |

## Roadmap

### Horizonte 1 — proximos 3 meses

**Job de conciliacao diaria.** Compara, por comerciante e por dia, a soma do livro com o
read model e abre incidente automatico na divergencia. Hoje a divergencia so apareceria
se alguem reclamasse — e esse e o maior buraco operacional do desenho atual.

**Expurgo automatico de `evento_processado` e `outbox_event`.** As duas tabelas crescem
indefinidamente. O metodo de expurgo existe no repositorio, falta o agendamento. A regra
e critica: nunca apagar `evento_processado` antes da retencao do topico, sob pena de
reabrir a janela de duplicacao.

**Particionamento temporal do livro.** `PARTITION BY RANGE (data_competencia)` com
particao mensal. Hoje a tabela e unica; em 2 ou 3 anos de operacao o indice fica grande o
bastante para degradar a escrita.

**Dashboard de SLO no Grafana** com error budget burn rate, nao so graficos de latencia.

### Horizonte 2 — 3 a 9 meses

**Projecoes adicionais sobre o mesmo stream.** Consolidado mensal, por categoria, por
canal. Cada uma e um novo consumidor do mesmo topico — zero impacto no produtor. E aqui
que a decisao por eventos (ADR-0002) comeca a pagar dividendos.

**Multi-moeda** com taxa de cambio na data de competencia. O modelo ja carrega `moeda`;
falta a entidade de taxa e a decisao de negocio sobre qual cotacao usar.

**Exportacao de relatorio** (CSV/PDF) de forma assincrona, com link temporario — nao no
caminho sincrono da API.

**Read-your-writes opcional.** Sticky read por sessao: logo apos escrever, a consulta do
proprio comerciante consulta o livro em vez do read model. Resolve o caso mais incomodo da
consistencia eventual sem reintroduzir acoplamento no caminho geral.

**Tiering de dados frios** para S3 + Athena. Lancamentos com mais de 2 anos saem do
Postgres e continuam consultaveis.

### Horizonte 3 — 9 meses em diante

**Conciliacao bancaria via Open Finance**, confrontando o caixa declarado com o
extrato real.

**Alertas preditivos de saldo negativo**, com modelo sobre a serie historica diaria —
o dado para isso ja existe no `saldo_diario`.

**Multi-regiao ativa-ativa** com MirrorMaker 2, caso o SLA suba para 99,99%. Decisao cara,
que so se justifica com exigencia contratual explicita.

**FinOps por tenant**: rotular custo por comerciante para entender a margem real por cliente.

## Se eu tivesse mais tempo nesta entrega

Em ordem de valor:

1. **Teste de caos** — derrubar o ms-consolidado durante uma carga de escrita e medir, com
   numero, que a escrita nao degrada. Hoje isso esta argumentado no desenho e verificado
   indiretamente; mereceria uma prova direta.
2. **Teste de concorrencia da idempotencia** — N threads com a mesma `Idempotency-Key`
   simultaneamente, confirmando que exatamente um lancamento e criado. O caminho esta
   implementado e testado funcionalmente, mas nao sob corrida real.
3. **Terraform** do ambiente AWS descrito na estimativa de custos. Hoje o `deploy/k8s`
   descreve a aplicacao, mas a infraestrutura em volta (VPC, RDS, MSK, ElastiCache) esta
   so na estimativa de custos, nao em codigo.
4. **Testes de contrato com Pact** alem do teste de schema, para cobrir tambem a API REST
   do backfill.
5. **Ambiente de staging com dados sinteticos** para rodar o teste de carga continuamente,
   e nao so sob demanda.

O pipeline de CI (build, testes com Testcontainers, CodeQL, gitleaks, Trivy e scan de
imagem) ja esta em [.github/workflows/ci.yml](../../.github/workflows/ci.yml).

## Divida tecnica conhecida

| Item | Impacto | Esforco |
|---|---|---|
| Sem expurgo de `evento_processado` e `outbox_event` | tabelas crescem sem limite | baixo |
| Sem conciliacao automatica livro × read model | divergencia so aparece por reclamacao | medio |
| Rebuild le a API REST em vez de dar replay no topico | acoplamento sincrono numa operacao administrativa | medio |
| Propagacao do token do admin no backfill | o ideal e client credentials proprio | baixo |
| Sem particionamento do livro | degrada com anos de historico | medio |
| Serializacao do cache e contrato implicito | mudar `SaldoDiarioView` exige limpar o cache no deploy | baixo |
