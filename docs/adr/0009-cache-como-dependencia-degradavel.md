# ADR-0009 — Cache como otimizacao degradavel, nao dependencia critica

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

O consolidado precisa sustentar 50 req/s com p95 abaixo de 200 ms. O padrao de acesso ajuda:
o saldo do mesmo dia e consultado repetidamente ao longo do dia, por pessoas e por telas.
Cache resolve bem.

O risco e sutil: ao adicionar Redis para melhorar a disponibilidade, cria-se mais um
componente cuja queda pode **reduzir** a disponibilidade. O requisito tolera 5% de perda —
seria constrangedor estourar essa margem por causa de uma otimizacao.

## Decisao

Redis como **cache-aside com TTL de 60 s**, tratado como dependencia opcional:

1. `CacheErrorHandler` captura toda falha de cache, registra e **segue para o banco**.
2. O health check de readiness **nao** inclui Redis — sem ele o servico ainda atende.
3. TTL curto: a consistencia ja e eventual por desenho, e um cache longo transformaria
   segundos de defasagem em minutos.
4. Invalidacao ativa (`@CacheEvict`) a cada evento aplicado, para que o TTL seja o teto e
   nao o tempo tipico de propagacao.

## Alternativas consideradas

### Sem cache
Defensavel: 50 req/s em `saldo_diario` com chave primaria composta e carga baixa para o
Postgres. Descartada por nao deixar margem para crescimento e por concentrar no banco um
trafego que e trivialmente cacheavel. O desenho, porem, funciona sem Redis — e e isso que
o `CacheErrorHandler` garante.

### Cache local (Caffeine)
Sem dependencia de rede e mais rapido. Descartada porque cada replica teria uma visao
diferente do saldo, e a invalidacao por evento so alcancaria a replica que consumiu a
mensagem — duas consultas seguidas poderiam devolver valores diferentes.

### Redis como store primario
Ver ADR-0005: float nao serve para dinheiro, e o read model precisa sobreviver a reinicio.

### Readiness incluindo o Redis
Pareceria mais correto e seria o contrario: o Kubernetes tiraria do balanceador replicas
que ainda conseguem responder pelo banco, **aumentando** a perda justo no momento de falha.

## Consequencias

**Positivas**
- Taxa de acerto esperada acima de 90% no padrao real de acesso.
- Queda do Redis degrada latencia, nao disponibilidade.
- `maxmemory-policy allkeys-lru` evita que o Redis morra por memoria em vez de evictar.

**Negativas**
- Janela de ate 60 s entre a aplicacao de um evento e a visibilidade, caso a invalidacao
  falhe (a falha e registrada em log e metrica).
- Mais um componente para operar e monitorar.
- Serializacao do valor em cache e um contrato implicito: mudar `SaldoDiarioView` exige
  limpar o cache no deploy, ou tolerar deserializacao falha (tratada pelo error handler).
