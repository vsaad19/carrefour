# Arquitetura de transicao

Atende ao requisito diferencial "Desenho da solucao da Arquitetura de Transicao,
considerando uma migracao de legado".

## Premissa

O enunciado nao descreve o legado, entao a premissa esta declarada: existe um sistema
monolitico de retaguarda que ja registra o caixa dos comerciantes, com banco proprio, e
que nao pode parar durante a migracao. O objetivo e extrair o fluxo de caixa sem big bang
e sem janela de indisponibilidade.

## Estrategia: Strangler Fig

```mermaid
flowchart TB
    subgraph f1["Fase 1 — Captura"]
        C1["Cliente"] --> G1["Gateway"]
        G1 --> LEG1["Monolito legado"]
        LEG1 --> DBL1[("DB legado")]
        DBL1 -.->|CDC Debezium| K1{{"Kafka"}}
        K1 --> MSC1["ms-consolidado<br/><i>sombra</i>"]
    end

    subgraph f2["Fase 2 — Escrita dupla"]
        C2["Cliente"] --> G2["Gateway"]
        G2 -->|"POST /lancamentos<br/>canary por merchant"| MSL2["ms-lancamentos"]
        G2 --> LEG2["Monolito legado"]
        MSL2 --> K2{{"Kafka"}}
        LEG2 -.->|CDC| K2
        K2 --> MSC2["ms-consolidado"]
    end

    subgraph f3["Fase 3 — Alvo"]
        C3["Cliente"] --> G3["Gateway"]
        G3 --> MSL3["ms-lancamentos"]
        G3 --> MSC3["ms-consolidado"]
        MSL3 --> K3{{"Kafka"}} --> MSC3
        LEG3["Legado<br/><i>sem fluxo de caixa</i>"]
    end

    f1 --> f2 --> f3
```

## Fase 1 — Captura sem tocar no legado (2 a 3 semanas)

Debezium le o WAL do banco legado e publica no mesmo topico `fluxo-caixa.lancamentos.v1`,
com um adaptador que traduz o schema fisico do legado para o evento v1.

O ms-consolidado sobe em **modo sombra**: consome, calcula e **nao atende trafego**.

- Risco para o legado: praticamente zero (CDC e leitura do log de replicacao).
- Entregavel: comparacao diaria entre o consolidado novo e o relatorio do legado.
- Criterio de saida: divergencia zero por 14 dias consecutivos.

A fase 1 existe para responder a uma pergunta antes de qualquer risco: **o modelo novo
calcula o mesmo numero que o legado?** Se nao calcula, o problema e de entendimento do
dominio, e descobrir isso agora custa barato.

## Fase 2 — Escrita no novo servico, por comerciante (4 a 6 semanas)

O gateway passa a rotear `POST /lancamentos` para o ms-lancamentos, com canary **por
comerciante** (nao por porcentagem de trafego): assim o caixa de um comerciante nunca fica
dividido entre dois sistemas.

```
Semana 1 .... 1 comerciante interno
Semana 2 .... 5% dos comerciantes
Semana 3 .... 25%
Semana 4 .... 50%
Semana 5 .... 100%
```

Nessa fase o Kafka recebe eventos das **duas** fontes. O consolidado nao precisa saber a
origem — ele deduplica por `eventId`, e a chave de particao continua sendo `merchantId`.

**Rollback:** feature flag no gateway, por comerciante, com efeito imediato. Os lancamentos
ja gravados no servico novo continuam alimentando o consolidado via Kafka; nada se perde.

**Leitura durante a fase 2:** o consolidado novo ja atende todo mundo, porque recebe os
dois fluxos. Essa e a vantagem de ter feito a fase 1.

## Fase 3 — Leitura e descomissionamento (2 a 4 semanas)

1. Telas de relatorio apontam para o ms-consolidado.
2. O modulo de fluxo de caixa do legado e congelado (somente leitura).
3. Um periodo de observacao de 30 dias com o CDC ainda ligado, como rede de seguranca.
4. CDC desligado, modulo removido, tabelas do legado arquivadas conforme a retencao fiscal.

## Reconciliacao — o controle que sustenta a migracao

Job diario comparando, por comerciante e por dia:

```sql
-- fonte da verdade nova
select merchant_id, data_competencia,
       sum(case when tipo = 'CREDITO' then valor else -valor end) as saldo
from lancamento group by 1, 2;
```

contra o read model e contra o relatorio do legado. Qualquer divergencia abre incidente
automatico com o periodo afetado.

Correcao: `POST /consolidado/reprocessamentos` reconstroi o periodo. Como o read model e
descartavel, a correcao nao toca dado de origem.

## Riscos da transicao

| Risco | Probabilidade | Impacto | Mitigacao |
|---|---|---|---|
| Schema do legado nao mapeia para o evento v1 | alta | alto | Descoberto na fase 1, antes de qualquer risco operacional |
| Divergencia de arredondamento (legado em float) | media | alto | Reconciliacao com tolerancia zero; `numeric` dos dois lados no comparativo |
| Comerciante com caixa dividido entre os dois sistemas | baixa | alto | Canary por comerciante, nunca por porcentagem de trafego |
| CDC gerando carga no banco legado | baixa | medio | Replica dedicada para o Debezium |
| Fuso horario diferente no conceito de "dia" | media | alto | Explicitado e testado na fase 1 — e a causa classica de divergencia de 1 dia |

## Cronograma

```mermaid
gantt
    dateFormat YYYY-MM-DD
    axisFormat %b/%d
    section Fase 1 — Captura
    CDC + adaptador de schema      :a1, 2027-01-05, 10d
    Consolidado em sombra          :a2, after a1, 5d
    Reconciliacao (14 dias)        :a3, after a2, 14d
    section Fase 2 — Escrita
    Gateway + feature flag         :b1, after a3, 5d
    Canary por comerciante         :b2, after b1, 25d
    section Fase 3 — Corte
    Leitura no servico novo        :c1, after b2, 5d
    Observacao com rede de seguranca :c2, after c1, 30d
    Descomissionamento             :c3, after c2, 5d
```

Total: cerca de 4 meses, com reversibilidade em todas as fases.
