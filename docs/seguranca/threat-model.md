# Modelo de ameacas e criterios de seguranca

Atende ao requisito diferencial "Criterios de seguranca para consumo (integracao) de servicos".

## Superficie exposta

```mermaid
flowchart LR
    INT["Internet"] -->|TLS 1.3| GW["API Gateway<br/>authn, rate limit, WAF"]
    GW -->|mTLS, rede interna| L["ms-lancamentos"]
    GW -->|mTLS, rede interna| C["ms-consolidado"]
    C -.->|"token propagado<br/>somente no rebuild"| L
    L --> DBL[("RDS")]
    C --> DBC[("RDS")]
    L --> K{{"Kafka"}}
    C --> K
    L -.->|JWKS| IDP["Keycloak"]
    C -.->|JWKS| IDP

    classDef publico fill:#fce8e6,stroke:#d93025
    class INT,GW publico
```

Nenhum dos dois servicos e exposto diretamente. O unico ponto publico e o gateway.

## STRIDE

| Ameaca | Cenario concreto | Controle |
|---|---|---|
| **Spoofing** | Chamar a API sem ser o comerciante | OAuth2/OIDC, JWT assinado, validacao por JWKS com rotacao |
| **Tampering** | Alterar o valor de um lancamento ja registrado | Livro append-only: nao existe UPDATE nem DELETE; correcao so por estorno |
| **Repudiation** | "Eu nao lancei isso" | `criado_por` e `criado_em` em cada linha; outbox como trilha da publicacao |
| **Information disclosure** | Ler o caixa de outro comerciante | `merchantId` sempre do token; toda query filtra por ele |
| **Denial of service** | Avalanche no endpoint de leitura | Rate limit no gateway, `@ConcurrencyLimit` como bulkhead, HPA |
| **Elevation of privilege** | Comerciante fechando o dia ou reprocessando | Papeis distintos por operacao, verificados com `@PreAuthorize` |

## A ameaca mais provavel: IDOR

Num sistema multi-tenant, o erro mais comum e aceitar o identificador do cliente:

```java
// VULNERAVEL — qualquer um troca o id na URL e le o caixa alheio
@GetMapping("/{merchantId}/consolidado/{data}")
public Saldo buscar(@PathVariable UUID merchantId, ...)
```

A implementacao nao expoe `merchantId` em nenhuma rota. Ele vem exclusivamente da claim
`merchant_id` do token:

```java
public static UUID id(Jwt jwt) {
    var valor = jwt.getClaimAsString(CLAIM);
    if (valor == null || valor.isBlank()) throw new TokenSemMerchantException();
    return UUID.fromString(valor);
}
```

Verificado por teste: `LancamentoApiIT.isolamentoMultiTenant` confirma que o comerciante B
recebe 404 ao pedir um lancamento do comerciante A.

## Papeis

| Papel | Permite | Para quem |
|---|---|---|
| `LANCAMENTO_ESCRITA` | registrar e estornar | comerciante, back-office |
| `LANCAMENTO_LEITURA` | consultar extrato | comerciante, back-office |
| `LANCAMENTO_FECHAMENTO` | fechar o dia | back-office |
| `CONSOLIDADO_LEITURA` | consultar saldo | comerciante, back-office, ERP |
| `CONSOLIDADO_ADMIN` | reprocessar periodo | operacao |
| `SERVICO_INTERNO` | backfill `/internal` | apenas o ms-consolidado |

Separar `LANCAMENTO_ESCRITA` de `LANCAMENTO_FECHAMENTO` e proposital: fechar o dia e
irreversivel pela API e nao deve estar no mesmo papel do uso cotidiano.

## Criterios para consumo de servicos (integracao)

| Criterio | Como e aplicado |
|---|---|
| Transporte cifrado | TLS 1.3 na borda; mTLS entre servicos (service mesh ou sidecar) |
| Autenticacao servico-a-servico | Papel `SERVICO_INTERNO`; em producao, client credentials pelo Keycloak |
| Menor privilegio | A API `/internal` so faz leitura e so existe para o rebuild |
| Timeout obrigatorio | `HttpClientSettings` com connect 2 s / read 10 s — sem default infinito |
| Retry com backoff e jitter | `@Retryable` com multiplicador 2 e jitter; evita retry storm sincronizado |
| Bulkhead | `@ConcurrencyLimit` isola o caminho de leitura do de rebuild |
| Rede fechada por padrao | NetworkPolicy `nega-tudo` + liberacoes explicitas |
| Validacao de entrada | Bean Validation na borda + invariantes no agregado |
| Sem segredo em repositorio | `ExternalSecret` apontando para o AWS Secrets Manager |
| Resposta de erro sem vazamento | RFC 7807; `include-message: never`, `include-stacktrace: never` |

## Dados e LGPD

| Aspecto | Decisao |
|---|---|
| Dado pessoal armazenado | Minimo: `merchantId` (pseudonimo) e `criado_por`. Nao ha CPF, nome ou endereco. |
| Dado financeiro | Valores por comerciante, cifrados em repouso (KMS no RDS) |
| Retencao | Lancamentos: 5 anos (exigencia fiscal). `evento_processado`: 7 dias, nunca menos que a retencao do topico |
| Direito de acesso | Atendido pelo proprio extrato (`GET /lancamentos`) |
| Logs | Sem valor, sem descricao, sem identificador pessoal — so ids tecnicos |

## Pipeline

| Etapa | Ferramenta | Bloqueia o merge? |
|---|---|---|
| SCA (dependencias) | Dependabot + Trivy | sim, para vulnerabilidade critica |
| SAST | CodeQL / SonarQube | sim, para issue bloqueante |
| Imagem de container | Trivy | sim, para critica |
| Secret scanning | gitleaks | sim, sempre |
| DAST | OWASP ZAP em staging | nao, mas abre incidente |

## Hardening ja aplicado no runtime

- Container sem root (`runAsNonRoot`, uid 10001), `readOnlyRootFilesystem`, `capabilities: drop ALL`.
- `seccompProfile: RuntimeDefault`.
- CSRF desabilitado com justificativa: API stateless sem cookie nao tem superficie de CSRF.
- `frameOptions: deny` contra clickjacking.
- Endpoints de actuator restritos a `health`, `info`, `prometheus` e `metrics`.
- `/dev/token` existe **apenas** no profile `dev` — o bean nao e criado em producao.
