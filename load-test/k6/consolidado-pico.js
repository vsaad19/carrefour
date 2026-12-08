// Prova do requisito nao funcional: 50 req/s no consolidado com no maximo 5% de perda.
//
//   k6 run -e TOKEN=$TOKEN -e BASE_URL=http://localhost:8082 load-test/k6/consolidado-pico.js
//
// O resultado da execucao de referencia esta versionado em docs/nfr/teste-carga.md.
import http from 'k6/http';
import { check } from 'k6';
import { Rate, Trend } from 'k6/metrics';

const perda = new Rate('requisicoes_perdidas');
const latencia = new Trend('latencia_consolidado');

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8082';
const TOKEN = __ENV.TOKEN;

export const options = {
  scenarios: {
    pico: {
      executor: 'constant-arrival-rate',
      rate: 50,                  // 50 requisicoes por segundo, como no enunciado
      timeUnit: '1s',
      duration: '3m',
      preAllocatedVUs: 20,
      maxVUs: 100,
    },
  },
  thresholds: {
    // O enunciado tolera ate 5% de perda. O alvo interno e 10x melhor que isso.
    http_req_failed: ['rate<0.05'],
    requisicoes_perdidas: ['rate<0.005'],
    http_req_duration: ['p(95)<200', 'p(99)<500'],
  },
};

// Datas repetidas de proposito: e o padrao real de acesso e o que o cache absorve.
const DIAS = 7;

export default function () {
  const dia = new Date();
  dia.setDate(dia.getDate() - Math.floor(Math.random() * DIAS));
  const data = dia.toISOString().slice(0, 10);

  const res = http.get(`${BASE_URL}/api/v1/consolidado/${data}`, {
    headers: { Authorization: `Bearer ${TOKEN}` },
    tags: { endpoint: 'consolidado_dia' },
  });

  const ok = check(res, {
    'status 200': (r) => r.status === 200,
    'tem saldo': (r) => r.status === 200 && r.json('saldo') !== undefined,
    'tem asOf': (r) => r.status === 200 && r.json('asOf') !== undefined,
  });

  perda.add(!ok);
  latencia.add(res.timings.duration);
}
