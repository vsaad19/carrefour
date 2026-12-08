# C4 — Nivel 1: Contexto

O comerciante precisa de duas coisas: registrar o que entra e o que sai do caixa, e ver
o saldo consolidado de cada dia. O enunciado trata essas duas coisas como **servicos
distintos**, e a arquitetura leva isso a serio: elas tem donos, bancos e perfis de carga
diferentes.

```mermaid
C4Context
    title Contexto — Controle de Fluxo de Caixa

    Person(comerciante, "Comerciante", "Registra lancamentos e acompanha o saldo diario")
    Person(backoffice, "Back-office", "Estorna, fecha o dia e solicita reprocessamento")

    System_Boundary(fc, "Plataforma de Fluxo de Caixa") {
        System(lancamentos, "Controle de Lancamentos", "Livro append-only de creditos e debitos. Fonte da verdade.")
        System(consolidado, "Consolidado Diario", "Relatorio de saldo por dia. Projecao derivada do livro.")
    }

    System_Ext(idp, "Keycloak", "Emissao e validacao de token OIDC")
    System_Ext(erp, "ERP / Conciliacao", "Consome o consolidado (evolucao futura)")

    Rel(comerciante, lancamentos, "Registra lancamento", "HTTPS/JSON")
    Rel(comerciante, consolidado, "Consulta saldo do dia", "HTTPS/JSON")
    Rel(backoffice, lancamentos, "Estorna / fecha o dia", "HTTPS/JSON")
    Rel(backoffice, consolidado, "Reprocessa periodo", "HTTPS/JSON")
    Rel(lancamentos, consolidado, "Publica eventos de lancamento", "Kafka, assincrono")
    Rel(comerciante, idp, "Autentica", "OIDC")
    Rel(erp, consolidado, "Le saldo consolidado", "HTTPS/JSON")
```

## A relacao que define o desenho

A unica seta entre os dois sistemas e **assincrona e unidirecional**: lancamentos publica,
consolidado consome. Nao existe chamada sincrona de lancamentos para consolidado.

E isso que cumpre o requisito do enunciado:

> O servico de controle de lancamento nao deve ficar indisponivel se o sistema de
> consolidado diario cair.

Se o consolidado inteiro desaparecer, o lancamento continua sendo aceito, persistido e
enfileirado. Quando o consolidado voltar, ele processa o acumulado e converge.

## Atores e o que cada um precisa

| Ator | Precisa | Onde e atendido |
|---|---|---|
| Comerciante | registrar entrada/saida sem perder nada | ms-lancamentos (durabilidade 100%) |
| Comerciante | ver o saldo do dia rapido | ms-consolidado (p95 < 200 ms, cache) |
| Back-office | corrigir erro sem apagar historico | ms-lancamentos (estorno por contra-lancamento) |
| Back-office | consertar divergencia no relatorio | ms-consolidado (rebuild a partir do livro) |
