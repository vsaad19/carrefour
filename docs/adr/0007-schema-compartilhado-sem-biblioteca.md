# ADR-0007 — Contrato por schema, sem biblioteca compartilhada

**Status:** Aceita · **Data:** 2026-12-07

## Contexto

Os dois servicos precisam concordar sobre o formato do evento de lancamento. O reflexo
comum e criar um modulo `commons-eventos` com as classes compartilhadas.

## Decisao

O contrato e o **schema versionado** em
[docs/contracts/lancamento-evento-v1.schema.json](../contracts/lancamento-evento-v1.schema.json).
Cada servico tem sua propria copia do record Java, e cada lado tem um teste de contrato:

- `EventoLancamentoV1Test` no **produtor** falha se um campo obrigatorio sumir ou mudar de nome.
- `EventoLancamentoV1Test` no **consumidor** falha se ele deixar de ler o evento documentado
  ou de tolerar campos novos.

## Alternativas consideradas

### Biblioteca compartilhada (`commons-eventos`)
Parece economia de codigo e e, na pratica, acoplamento de ciclo de vida: subir a versao do
evento obriga a liberar a lib e **redeployar os dois servicos juntos**. Os bounded contexts
perdem a independencia que o ADR-0001 comprou, e a lib vira deposito de utilitarios que
ninguem consegue mais remover.

### Schema Registry (Avro/Protobuf + Confluent Schema Registry)
E a resposta certa em escala: valida compatibilidade no momento da publicacao, nao no
build. Descartada **nesta fase** por acrescentar mais um servico critico ao ambiente para
um unico topico com dois participantes. Registrada como evolucao; o schema versionado ja
esta no formato que facilita a migracao.

### Nenhum contrato formal ("o JSON e o contrato")
Funciona ate alguem renomear um campo numa sexta-feira.

## Consequencias

**Positivas**
- Os servicos evoluem e sao deployados de forma independente.
- Quebra de contrato aparece no build do lado que quebrou, com mensagem clara.
- O consumidor e um *tolerant reader*: ignora campos desconhecidos e usa wrappers em vez de
  primitivos, de modo que campo ausente vira `null` e cai na validacao de dominio, em vez de
  estourar na desserializacao e ir direto para a DLT.

**Negativas**
- Duplicacao deliberada do record nos dois servicos — custo aceito em troca da independencia.
- A compatibilidade e verificada no build, nao em tempo de publicacao: um produtor sem teste
  atualizado ainda pode publicar algo incompativel.

## Regras de evolucao do schema

| Mudanca | Permitida em v1? |
|---|---|
| Adicionar campo opcional | Sim — o consumidor ignora o que nao conhece |
| Tornar obrigatorio um campo que era opcional | Nao — exige v2 |
| Remover ou renomear campo | Nao — exige v2 |
| Mudar tipo de um campo | Nao — exige v2 |

A v2 convive com a v1 no mesmo topico (`schemaVersion` no payload) ate todos os consumidores
migrarem.
