# ADR-0004 — Consistencia eventual explicita, com `asOf` na resposta

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

Com comunicacao assincrona (ADR-0002), o consolidado reflete um lancamento alguns instantes
depois do registro. Isso e uma decisao de **negocio**, nao so tecnica: o comerciante pode
registrar uma venda e, ao consultar o saldo logo em seguida, ainda nao ve-la.

## Decisao

Assumir consistencia eventual, com dois compromissos explicitos:

1. **SLO de defasagem**: p95 do lag entre registro e aplicacao no consolidado abaixo de 5 s,
   medido pela metrica `consolidado_lag_evento`.
2. **Honestidade na API**: toda resposta carrega `asOf`, o momento do ultimo evento aplicado.
   O cliente sabe ate quando aquele numero vale.

## Alternativas consideradas

### Consistencia forte (leitura direto do livro de lancamentos)
Eliminaria a defasagem, mas reintroduz o acoplamento que o ADR-0002 removeu e nao suporta
50 req/s sobre um historico crescente. Trocaria um problema visivel e medido por um
problema de disponibilidade.

### Read-your-writes (consultar o livro quando o cliente acabou de escrever)
Resolveria o caso mais incomodo — ver a propria venda recem-lancada. Descartada por
devolver o acoplamento sincrono justamente no caminho mais usado. Fica registrada como
evolucao possivel via "sticky read" por sessao.

### Nao expor nada e torcer
E o que a maioria dos sistemas faz. Transforma defasagem normal em chamado de suporte
("o saldo esta errado"), porque o cliente nao tem como distinguir atraso de erro.

## Consequencias

**Positivas**
- A leitura escala sem tocar a escrita.
- Queda do consolidado vira lag, nao erro.
- `asOf` da ao cliente o vocabulario para distinguir defasagem de divergencia, e ao suporte
  um dado objetivo para investigar.

**Negativas**
- O requisito precisa ser comunicado ao negocio — nao e detalhe de implementacao.
- Telas que exigem leitura imediata apos escrita precisam de tratamento proprio.
- Divergencia real so e detectavel por conciliacao periodica (job comparando a soma do
  livro com o read model) — previsto no roadmap.

## Contrapartida que torna isso aceitavel

O read model e **descartavel**: `POST /consolidado/reprocessamentos` reconstroi qualquer
periodo a partir do livro. Divergencia e incidente operacional recuperavel, nunca perda de dado.
