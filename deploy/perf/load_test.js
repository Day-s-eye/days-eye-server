// API 응답 부하 테스트 (k6, 내 노트북에서 실행)
//
// 로그인한 사용자가 자주 부르는 조회 API 6개를 동시 사용자 10명 → 50명 → 100명으로
// 4분씩 부르고, 단계마다 초당 처리 수·평균·p95·오류율을 표로 출력한다.
// 조회만 하므로 데이터가 바뀌지 않고 OCR·LLM 비용도 들지 않는다.
//
//   mkdir -p perf-results
//   LOGIN_ID=<아이디> PASSWORD='<비밀번호>' BOOK_ID=<책 id> k6 run deploy/perf/load_test.js
//
// - 로그인은 시작할 때 한 번만 한다 (로그인 API는 IP당 분당 20회 제한).
// - 액세스 토큰이 30분이라 전체를 약 14분으로 맞췄다.
// - BASE_URL을 주면 다른 서버(예: http://localhost:8080/api/v1)에도 쓸 수 있다.
import http from 'k6/http';
import { check, sleep, fail } from 'k6';

const BASE = __ENV.BASE_URL || 'https://d3ty5cf7wfp34j.cloudfront.net/api/v1';
const STAGE_MIN = Number(__ENV.STAGE_MINUTES || 4);
const STAGES = [10, 50, 100];
const P95_MS = Number(__ENV.P95_MS || 500);

// 단계마다 따로 시나리오를 두어 결과를 단계별로 나눠 본다 (k6가 요청에 scenario 태그를 붙임)
const scenarios = {};
const thresholds = {};
STAGES.forEach((vus, i) => {
  const name = `vu${vus}`;
  scenarios[name] = {
    executor: 'constant-vus',
    vus,
    duration: `${STAGE_MIN}m`,
    startTime: `${i * (STAGE_MIN + 0.5)}m`, // 단계 사이 30초 쉼
    gracefulStop: '20s',
  };
  thresholds[`http_req_duration{scenario:${name}}`] = [`p(95)<${P95_MS}`];
  thresholds[`http_req_failed{scenario:${name}}`] = ['rate<0.01'];
  thresholds[`http_reqs{scenario:${name}}`] = ['count>=0']; // 요약에 단계별 요청 수를 남기려고
});

export const options = {
  scenarios,
  thresholds,
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'max'],
};

export function setup() {
  if (!__ENV.LOGIN_ID || !__ENV.PASSWORD || !__ENV.BOOK_ID) {
    fail('LOGIN_ID, PASSWORD, BOOK_ID 환경변수를 주세요');
  }
  const res = http.post(
    `${BASE}/auth/login`,
    JSON.stringify({ loginId: __ENV.LOGIN_ID, password: __ENV.PASSWORD }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'login' } },
  );
  if (res.status !== 200) fail(`로그인 실패 ${res.status}: ${res.body}`);
  const token = res.json('accessToken');

  const bookId = __ENV.BOOK_ID;
  const book = http.get(`${BASE}/books/${bookId}`, { headers: { Authorization: `Bearer ${token}` } });
  if (book.status !== 200) fail(`책 ${bookId}을 볼 수 없음 ${book.status}: ${book.body}`);
  return { token, bookId, projectId: book.json('projectId') };
}

export default function (data) {
  const params = (name) => ({ headers: { Authorization: `Bearer ${data.token}` }, tags: { name } });
  const reqs = [
    ['GET', `${BASE}/users/me`, null, params('users/me')],
    ['GET', `${BASE}/projects?page=0&size=20`, null, params('projects')],
    ['GET', `${BASE}/projects/${data.projectId}`, null, params('projects/{id}')],
    ['GET', `${BASE}/projects/${data.projectId}/books`, null, params('projects/{id}/books')],
    ['GET', `${BASE}/books/${data.bookId}`, null, params('books/{id}')],
    ['GET', `${BASE}/books/${data.bookId}/pages`, null, params('books/{id}/pages')],
  ];
  // 화면 하나를 여는 것처럼 한꺼번에 보내고, 사람이 화면을 보는 시간만큼 쉰다
  const responses = http.batch(reqs);
  responses.forEach((r) => check(r, { '200': (x) => x.status === 200 }));
  sleep(1 + Math.random());
}

export function handleSummary(data) {
  const m = data.metrics;
  const sec = STAGE_MIN * 60;
  const rows = STAGES.map((vus) => {
    const s = `scenario:vu${vus}`;
    const d = m[`http_req_duration{${s}}`]?.values;
    const f = m[`http_req_failed{${s}}`]?.values;
    const c = m[`http_reqs{${s}}`]?.values;
    if (!d || !c) return `| ${vus}명 | - | - | - | - | - |`;
    return `| ${vus}명 | ${c.count} | ${(c.count / sec).toFixed(1)} | ${d.avg.toFixed(0)} ms | ${d['p(95)'].toFixed(0)} ms | ${(f.rate * 100).toFixed(2)} % |`;
  });
  const table = [
    '',
    `부하 테스트 결과 (${BASE}, 단계마다 ${STAGE_MIN}분)`,
    '',
    '| 동시 사용자 | 요청 수 | 초당 처리 | 평균 | p95 | 오류율 |',
    '| --- | --- | --- | --- | --- | --- |',
    ...rows,
    '',
    `목표: p95 ${P95_MS}ms 미만, 오류율 1% 미만 (넘으면 k6가 실패로 끝남)`,
    '',
  ].join('\n');
  const stamp = new Date(Date.now() + 9 * 3600 * 1000).toISOString().slice(5, 16).replace(/[-:]/g, '').replace('T', '_'); // 서울 시각 MMDD_HHMM
  return {
    stdout: table,
    [`perf-results/load_${stamp}.md`]: table,
    [`perf-results/load_${stamp}.json`]: JSON.stringify(data, null, 2),
  };
}
