# Architecture Decision Records

Cada ADR registra uma decisao que **custa caro para reverter** e o motivo pelo qual as
alternativas foram descartadas. Decisoes triviais nao viram ADR.

| # | Decisao | Status |
|---|---|---|
| [0001](0001-dois-servicos-em-vez-de-monolito.md) | Dois servicos em vez de um monolito modular | Aceita |
| [0002](0002-comunicacao-assincrona-por-eventos.md) | Comunicacao assincrona por eventos (Kafka) | Aceita |
| [0003](0003-transactional-outbox.md) | Transactional Outbox com relay no proprio servico | Aceita |
| [0004](0004-consistencia-eventual-com-asof.md) | Consistencia eventual explicita, com `asOf` na resposta | Aceita |
| [0005](0005-postgres-e-upsert-atomico.md) | PostgreSQL nos dois lados, agregacao por upsert atomico | Aceita |
| [0006](0006-idempotencia-em-dois-niveis.md) | Idempotencia no cliente e no consumidor | Aceita |
| [0007](0007-schema-compartilhado-sem-biblioteca.md) | Contrato por schema, sem biblioteca compartilhada | Aceita |
| [0008](0008-spring-boot-4-java-21.md) | Spring Boot 4 e Java 21 | Aceita |
| [0009](0009-cache-como-dependencia-degradavel.md) | Cache como otimizacao degradavel, nao dependencia critica | Aceita |
