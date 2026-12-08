// Carga de escrita: confirma que o caminho de lancamento sustenta o volume
// e que a idempotencia nao vira gargalo.
//
//   k6 run -e TOKEN=$TOKEN -e BASE_URL=http://localhost:8081 load-test/k6/lancamentos-escrita.js
import http from 'k6/http';
import { check } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8081';
const TOKEN = __ENV.TOKEN;

export const options = {
  scenarios: {
    escrita: {
      executor: 'constant-arrival-rate',
      rate: 25,
      timeUnit: '1s',
      duration: '2m',
      preAllocatedVUs: 20,
      maxVUs: 60,
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<300'],
  },
};

export default function () {
  const hoje = new Date().toISOString().slice(0, 10);
  const corpo = JSON.stringify({
    tipo: Math.random() > 0.35 ? 'CREDITO' : 'DEBITO',
    valor: Number((Math.random() * 1000 + 1).toFixed(2)),
    moeda: 'BRL',
    dataCompetencia: hoje,
    descricao: 'carga k6',
    categoria: 'TESTE_CARGA',
  });

  const res = http.post(`${BASE_URL}/api/v1/lancamentos`, corpo, {
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': uuidv4(),
      Authorization: `Bearer ${TOKEN}`,
    },
  });

  check(res, { 'criado 201': (r) => r.status === 201 });
}
