#!/usr/bin/env bash
# Fluxo ponta a ponta: registra um lancamento no ms-lancamentos e verifica que ele
# aparece no consolidado do ms-consolidado, atravessando outbox, Kafka e read model.
set -euo pipefail

LANCAMENTOS="${LANCAMENTOS_URL:-http://localhost:8081}"
CONSOLIDADO="${CONSOLIDADO_URL:-http://localhost:8082}"
MERCHANT="${MERCHANT_ID:-11111111-1111-1111-1111-111111111111}"
HOJE=$(date +%F)

echo "==> Emitindo token de desenvolvimento"
TOKEN=$(curl -sf -X POST "${LANCAMENTOS}/dev/token?merchantId=${MERCHANT}" \
  | sed -E 's/.*"access_token":"([^"]+)".*/\1/')

saldo_atual() {
  curl -sf -H "Authorization: Bearer ${TOKEN}" "${CONSOLIDADO}/api/v1/consolidado/${HOJE}" \
    | sed -E 's/.*"saldo":([-0-9.]+).*/\1/'
}

ANTES=$(saldo_atual)
echo "==> Saldo antes: ${ANTES}"

echo "==> Registrando credito de 150.00"
curl -sf -o /dev/null -X POST "${LANCAMENTOS}/api/v1/lancamentos" \
  -H "Authorization: Bearer ${TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: smoke-$(date +%s)-${RANDOM}" \
  -d "{\"tipo\":\"CREDITO\",\"valor\":150.00,\"moeda\":\"BRL\",\"dataCompetencia\":\"${HOJE}\",\"descricao\":\"smoke test\",\"categoria\":\"TESTE\"}"
echo "    lancamento aceito"

echo "==> Aguardando o consolidado refletir o evento (consistencia eventual)"
for i in $(seq 1 30); do
  DEPOIS=$(saldo_atual)
  if [ "${DEPOIS}" != "${ANTES}" ]; then
    echo "==> Saldo depois: ${DEPOIS}"
    echo "OK: o evento percorreu outbox -> Kafka -> read model em ate ${i}s"
    exit 0
  fi
  sleep 1
done

echo "FALHA: o consolidado nao refletiu o lancamento em 30s" >&2
exit 1
