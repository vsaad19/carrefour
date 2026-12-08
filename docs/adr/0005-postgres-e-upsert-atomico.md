# ADR-0005 — PostgreSQL nos dois lados, agregacao por upsert atomico

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

Duas escolhas de persistencia: o store do livro de lancamentos (escrita, ACID, auditoria)
e o store do read model (leitura rapida, agregacao incremental sob concorrencia).

## Decisao

**PostgreSQL 16 nos dois**, em instancias/bancos separados. No consolidado, a agregacao e
feita por um unico `INSERT ... ON CONFLICT DO UPDATE` com soma incremental.

```sql
insert into saldo_diario (...) values (...)
on conflict (merchant_id, data_competencia) do update set
    total_creditos = saldo_diario.total_creditos + excluded.total_creditos,
    saldo          = saldo_diario.saldo          + excluded.saldo,
    ...
```

## Alternativas consideradas

### MongoDB para o livro de lancamentos
Descartada sem hesitacao: dinheiro exige transacao forte e constraints declarativas. A
idempotencia aqui depende de um indice unico que o banco faz valer sob concorrencia.

### Redis como store do read model (nao so cache)
Rapido, e `INCRBYFLOAT` e atomico. Descartada porque float nao serve para dinheiro e
porque o read model precisa sobreviver a reinicio sem depender de replay completo.
Redis fica no papel que lhe cabe: cache (ADR-0009).

### Ler, somar em memoria e gravar (com lock otimista)
Caminho "natural" em JPA e errado aqui: dois consumidores processando eventos do mesmo
dia colidem, e o retry serializa o processamento justo no momento de pico. O upsert
empurra a concorrencia para o banco, que resolve com lock de linha de milissegundos.

### Event Sourcing completo no consolidado
Elegante e desnecessario: o livro de lancamentos **ja e** o event store. Duplicar o
conceito do lado da projecao so acrescentaria snapshots e complexidade.

## Consequencias

**Positivas**
- ACID onde importa, com constraints como ultima linha de defesa.
- Agregacao atomica, sem lock otimista nem retry no caminho quente.
- Uma unica tecnologia de banco para operar, backupear e monitorar.
- `greatest(atualizado_em, excluded.atualizado_em)` mantem o `asOf` monotonico mesmo com
  eventos chegando fora de ordem entre particoes.

**Negativas**
- O upsert usa SQL nativo: fora do JPQL, com sintaxe especifica de PostgreSQL. Trocar de
  banco exigiria reescrever essa query (aceito — nao ha intencao de trocar).
- Postgres escala verticalmente com mais facilidade que horizontalmente; a saida prevista
  e particionamento por data e tiering de dados frios.
