# Mapeamento de dominios funcionais e capacidades de negocio

O enunciado descreve o problema em um paragrafo. O primeiro trabalho do arquiteto e
transformar isso em dominios com fronteiras defensaveis.

## Core domain: Gestao de Fluxo de Caixa

```mermaid
mindmap
  root((Fluxo de Caixa))
    Lancamentos
      Registrar credito
      Registrar debito
      Estornar lancamento
      Consultar extrato
      Fechar o dia
    Consolidacao Diaria
      Calcular saldo do dia
      Servir serie por periodo
      Reconstruir periodo
      Expor defasagem (asOf)
    Identidade e Acesso
      Autenticar comerciante
      Autorizar por papel
      Isolar por merchant
    Relatorio e Notificacao
      Exportar extrato
      Avisar fechamento
```

## Subdominios e classificacao

| Subdominio | Tipo | Por que essa classificacao | Onde vive |
|---|---|---|---|
| **Lancamentos** | Core | E o registro do dinheiro. Erro aqui e perda irrecuperavel. | ms-lancamentos |
| **Consolidacao Diaria** | Core | E a resposta que o comerciante usa para decidir. | ms-consolidado |
| **Identidade e Acesso** | Supporting | Necessario, mas nao diferencia o negocio. | Keycloak + resource server |
| **Relatorio / Notificacao** | Generic | Resolvido por solucao de mercado. | fora do escopo desta entrega |

## Bounded contexts e linguagem ubiqua

### Contexto Lancamentos

| Termo | Significado preciso |
|---|---|
| **Lancamento** | Registro imutavel de uma movimentacao. Nunca alterado, nunca removido. |
| **Tipo** | `CREDITO` (entrada) ou `DEBITO` (saida). Define o sinal; o valor e sempre positivo. |
| **Data de competencia** | Dia do fluxo de caixa a que o lancamento pertence. Diferente da data de registro. |
| **Estorno** | Contra-lancamento de tipo invertido, na **mesma data de competencia** do original. |
| **Chave de idempotencia** | Identificador da intencao do cliente. Repetir a chave nao cria lancamento novo. |
| **Fechamento** | Marca o dia como encerrado. Depois dele, ajustes vao para a data corrente. |

### Contexto Consolidado

| Termo | Significado preciso |
|---|---|
| **Saldo diario** | `total_creditos - total_debitos` de um comerciante num dia. |
| **asOf** | Momento do ultimo evento aplicado. Diz ate quando o numero vale. |
| **Reprocessamento** | Reconstrucao do periodo a partir do livro. Nao altera a fonte da verdade. |
| **Evento processado** | Marca de deduplicacao. Impede que reentrega infle o saldo. |

## Relacao entre os contextos

```mermaid
flowchart LR
    L["Lancamentos<br/><i>upstream</i>"] -->|"Published Language<br/>evento v1"| C["Consolidado<br/><i>downstream</i>"]
    C -.->|"Conformist<br/>somente no rebuild"| L
```

- **Published Language**: o evento v1 e o contrato publico do upstream (ADR-0007).
- **Conformist** no rebuild: o consolidado consome a API do livro como ela e, sem exigir
  mudancas — e uma operacao administrativa, fora do caminho critico.

## Capacidades e onde cada uma e atendida

| Capacidade de negocio | Endpoint / mecanismo | SLO associado |
|---|---|---|
| Registrar movimentacao do caixa | `POST /api/v1/lancamentos` | 99,9% · p95 < 300 ms |
| Corrigir movimentacao errada | `POST /api/v1/lancamentos/{id}/estorno` | 99,9% |
| Conferir o extrato | `GET /api/v1/lancamentos` | 99,9% |
| Encerrar o dia | `POST /api/v1/fechamentos/{data}` | 99,9% |
| Ver o saldo do dia | `GET /api/v1/consolidado/{data}` | ≥ 95% (exigido) · p95 < 200 ms · 50 req/s |
| Acompanhar a evolucao no periodo | `GET /api/v1/consolidado` | ≥ 95% |
| Corrigir divergencia no relatorio | `POST /api/v1/consolidado/reprocessamentos` | operacao administrativa |
