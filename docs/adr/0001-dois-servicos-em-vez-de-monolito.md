# ADR-0001 — Dois servicos em vez de um monolito modular

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

O enunciado descreve dois servicos de negocio (controle de lancamentos e consolidado
diario) e impoe um requisito que fala diretamente sobre a fronteira entre eles:

> O servico de controle de lancamento nao deve ficar indisponivel se o sistema de
> consolidado diario cair.

A tentacao e ir direto para microsservicos porque "o enunciado disse dois servicos".
Isso nao e justificativa: a maioria dos sistemas desse tamanho seria mais bem servida por
um monolito modular, e um arquiteto que nao considera essa opcao esta decidindo por moda.

## Decisao

Dois servicos deployaveis independentemente: **ms-lancamentos** e **ms-consolidado**.

## Alternativas consideradas

### Monolito modular (um processo, dois modulos)
O que mais pesou a favor: operacao muito mais simples, transacao local entre escrita e
leitura, nenhuma consistencia eventual para explicar ao negocio, custo de infra menor.

Descartada por um motivo concreto: **no mesmo processo, os dois componentes compartilham
destino**. Um vazamento de memoria no caminho de agregacao, um pico de 50 req/s na leitura
ou um deploy ruim do relatorio derrubam tambem o registro de lancamentos. O requisito pede
exatamente o contrario, e nenhuma disciplina de codigo garante isolamento de falha dentro
de uma JVM.

### Monolito modular com bulkheads internos (pools separados)
Mitiga parte do problema (exaustao de thread pool), mas nao cobre falha de processo,
OOM, nem deploy. E torna o dimensionamento acoplado: escalar a leitura para o pico
significa escalar tambem a escrita.

### Serverless (Lambda + DynamoDB + EventBridge)
Custo operacional e financeiro menor nesta carga (~US$ 80/mes contra ~US$ 550). Descartada
como alvo principal por cold start no caminho de escrita, menor controle de latencia e
lock-in mais profundo — mas registrada como alternativa legitima em
[docs/custos/estimativa.md](../custos/estimativa.md).

## Consequencias

**Positivas**
- Isolamento de falha real: processos, bancos e deploys independentes.
- Dimensionamento independente — a leitura escala com o pico diario, a escrita nao.
- Cada servico tem SLO proprio (99,9% na escrita, 95% exigido na leitura).

**Negativas, assumidas conscientemente**
- Consistencia eventual entre escrita e leitura (ver ADR-0004).
- Mais infraestrutura: dois bancos, um broker, mais pipelines.
- Debug distribuido — mitigado com `correlationId` propagado ponta a ponta.
- Custo de infra maior que o de um monolito.

## Criterio de revisao

Se em um ano a leitura nunca passar de 5 req/s e o consolidado nunca cair sozinho,
a decisao deve ser reaberta: a complexidade nao estara se pagando.
