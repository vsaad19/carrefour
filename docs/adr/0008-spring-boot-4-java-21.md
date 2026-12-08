# ADR-0008 — Spring Boot 4 e Java 21

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

Escolha de plataforma para os dois servicos. O criterio nao e "o mais novo", e sim o que
reduz codigo de infraestrutura escrito a mao sem comprometer previsibilidade.

## Decisao

**Spring Boot 4.2.0** sobre **Java 21** (compilado com `release 21`, executa em JDK 21+).

## O que o Spring Boot 4 traz e esta efetivamente em uso

| Recurso | Onde | Substitui |
|---|---|---|
| `@Retryable`, `@ConcurrencyLimit` (`org.springframework.resilience`, Framework 7) | `LancamentosClient`, `ConsultaConsolidadoService`, `ReprocessamentoService` | Resilience4j como dependencia extra |
| Jackson 3 (`tools.jackson`) | serializacao de eventos | Jackson 2 |
| Starters granulares (`spring-boot-starter-webmvc`, `-flyway`, `-kafka`) | ambos os poms | starters monoliticos |
| Virtual threads (`spring.threads.virtual.enabled`) | ambos | pool de plataforma dimensionado na mao |
| `HttpClientSettings` + `ClientHttpRequestFactoryBuilder` | `RestClientConfig` | configuracao manual de timeout |

Resiliencia nativa do framework em vez de Resilience4j foi a escolha com mais impacto:
uma dependencia a menos, mesmas garantias para o que este sistema precisa (retry com
backoff e jitter, bulkhead por concorrencia). Circuit breaker completo continua sendo do
Resilience4j — se um dia for necessario, entra sem conflito.

## Alternativas consideradas

### Spring Boot 3.5 (LTS consolidado)
Mais material de referencia e menos risco de incompatibilidade de bibliotecas. Descartada
porque o Boot 4 ja esta GA e estavel, e porque adotar a versao anterior num projeto novo
significa planejar a migracao antes do primeiro deploy.

### Quarkus
Startup e footprint melhores, nativo de primeira classe. Descartada por maturidade de
ecossistema menor em bibliotecas de terceiros e por ser menos comum no mercado — o que
pesa na manutencao por um time que roda.

### Go
Excelente para o caminho de leitura. Descartada por falta de padronizacao equivalente para
transacao, ORM e resiliencia: muito mais codigo de infraestrutura escrito a mao.

### Java 25
Suportado pelo Boot 4 e disponivel na maquina. O build usa `release 21` para rodar tanto em
21 quanto em 25 — a compatibilidade do ambiente de execucao nao fica amarrada a versao da
estacao de quem compila.

## Consequencias

**Positivas**
- Menos dependencias de terceiros no caminho critico.
- Virtual threads encaixam no perfil do servico (I/O-bound) sem tuning de pool.
- Testcontainers via `@ServiceConnection`: teste de integracao contra Postgres e Kafka reais.

**Negativas**
- Jackson 3 muda pacotes (`tools.jackson.databind`) e quebra bibliotecas presas ao Jackson 2.
- Testcontainers 2 reorganizou os modulos (`testcontainers-postgresql`) — ponto de atencao
  em qualquer upgrade.
- Base de exemplos e respostas publicas ainda menor que a do Boot 3.
