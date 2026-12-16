import http from 'k6/http';
import crypto from 'k6/crypto';
import { check, sleep } from 'k6';
import { Rate } from 'k6/metrics';

const BASE_URL = __ENV.K6_GATEWAY_URL || 'http://host.docker.internal:8080';
const STUDENT_COUNT = Number(__ENV.DEMO_STUDENT_COUNT || '120');
const COURSE_ID = '11111111-1111-4111-8111-111111111101';
const CHALLENGE_ID = '33333333-3333-4333-8333-333333333301';
const PASSWORD = __ENV.DEMO_STUDENT_PASSWORD || 'DemoPass123!';

export const unexpectedErrors = new Rate('unexpected_errors');

export const options = {
  setupTimeout: '120s',
  scenarios: {
    mvp_120: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '15s', target: STUDENT_COUNT },
        { duration: '35s', target: STUDENT_COUNT },
        { duration: '10s', target: 0 },
      ],
      gracefulRampDown: '5s',
    },
  },
  thresholds: {
    unexpected_errors: ['rate<0.01'],
    http_req_failed: ['rate<0.01'],
    'http_req_duration{endpoint:rest}': ['p(95)<1500'],
    'http_req_duration{endpoint:ai}': ['p(95)<3000'],
  },
};

function base32Encode(bytes) {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  let bits = 0;
  let value = 0;
  let output = '';
  for (let i = 0; i < bytes.length; i++) {
    value = (value << 8) | bytes[i];
    bits += 8;
    while (bits >= 5) {
      output += alphabet[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) {
    output += alphabet[(value << (5 - bits)) & 31];
  }
  return output;
}

function base32Decode(str) {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  const clean = str.toUpperCase().replace(/=+$/, '');
  let bits = 0;
  let value = 0;
  const out = [];
  for (let i = 0; i < clean.length; i++) {
    const idx = alphabet.indexOf(clean[i]);
    if (idx < 0) continue;
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return new Uint8Array(out);
}

function deterministicTotpSecret(username) {
  const hex = crypto.sha256(`codepath-demo-totp:${username}`, 'hex');
  const bytes = new Uint8Array(20);
  for (let i = 0; i < 20; i++) {
    bytes[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return base32Encode(bytes);
}

function generateTotp(base32Secret) {
  const keyBytes = base32Decode(base32Secret);
  const counter = Math.floor(Date.now() / 1000 / 30);
  const msg = new Uint8Array(8);
  let c = counter;
  for (let i = 7; i >= 0; i--) {
    msg[i] = c & 0xff;
    c = Math.floor(c / 256);
  }
  const hmacHex = crypto.hmac('sha1', keyBytes.buffer, msg.buffer, 'hex');
  const hash = new Uint8Array(20);
  for (let i = 0; i < 20; i++) {
    hash[i] = parseInt(hmacHex.slice(i * 2, i * 2 + 2), 16);
  }
  const offset = hash[19] & 0x0f;
  const binCode =
    ((hash[offset] & 0x7f) << 24) |
    ((hash[offset + 1] & 0xff) << 16) |
    ((hash[offset + 2] & 0xff) << 8) |
    (hash[offset + 3] & 0xff);
  return String(binCode % 1000000).padStart(6, '0');
}

export function setup() {
  const tokens = [];
  for (let idx = 1; idx <= STUDENT_COUNT; idx++) {
    const username = `demo.alu${String(idx).padStart(3, '0')}`;
    const loginRes = http.post(
      `${BASE_URL}/api/v1/iam/auth/login`,
      JSON.stringify({ identifier: username, password: PASSWORD }),
      { headers: { 'Content-Type': 'application/json' }, tags: { phase: 'setup_login' } }
    );
    if (loginRes.status !== 200) {
      throw new Error(`Login fallo para ${username}: status=${loginRes.status} body=${loginRes.body}`);
    }
    const challengeToken = loginRes.json('challengeToken');
    const code = generateTotp(deterministicTotpSecret(username));

    const totpRes = http.post(
      `${BASE_URL}/api/v1/iam/auth/totp/verify`,
      JSON.stringify({ challengeToken, code }),
      { headers: { 'Content-Type': 'application/json' }, tags: { phase: 'setup_totp' } }
    );
    if (totpRes.status !== 200) {
      throw new Error(`TOTP verify fallo para ${username}: status=${totpRes.status} body=${totpRes.body}`);
    }
    const accessToken = totpRes.json('accessToken');
    if (!accessToken) {
      throw new Error(`Sin accessToken para ${username}: body=${totpRes.body}`);
    }
    tokens.push(accessToken);

    // Espaciar logins en setup (~14 req/s combinando login+totp = ~28 req/s -> margen amplio bajo 30 req/s burst 60 por IP)
    sleep(0.08);
  }
  return { tokens };
}

export default function (data) {
  const idx = (__VU - 1) % data.tokens.length;
  const token = data.tokens[idx];
  const headers = {
    Authorization: `Bearer ${token}`,
    'Content-Type': 'application/json',
  };

  const r1 = http.get(`${BASE_URL}/api/v1/academic/courses/${COURSE_ID}/roadmap`, {
    headers,
    tags: { endpoint: 'rest' },
  });
  const ok1 = check(r1, { 'roadmap 200': (r) => r.status === 200 });
  unexpectedErrors.add(!ok1);

  const r2 = http.get(`${BASE_URL}/api/v1/gamification/courses/${COURSE_ID}/ranking`, {
    headers,
    tags: { endpoint: 'rest' },
  });
  const ok2 = check(r2, { 'ranking 200': (r) => r.status === 200 });
  unexpectedErrors.add(!ok2);

  const r3 = http.get(`${BASE_URL}/api/v1/engagement/notifications`, {
    headers,
    tags: { endpoint: 'rest' },
  });
  const ok3 = check(r3, { 'notifications 200': (r) => r.status === 200 });
  unexpectedErrors.add(!ok3);

  if (__ITER % 2 === 0) {
    const r4 = http.post(
      `${BASE_URL}/api/v1/ai/tutor/chat`,
      JSON.stringify({
        course_id: COURSE_ID,
        challenge_id: CHALLENGE_ID,
        session_id: `k6-vu-${__VU}`,
        challenge_title: 'Suma Iterativa Demo',
        challenge_statement: 'Lee un entero N e imprime N * 2.',
        challenge_subtype: 'ALGORITHMS',
        language: 'python',
        student_code: 'n = int(input())',
        student_message: 'Como controlo el acumulador sin salir del rango?',
      }),
      { headers, tags: { endpoint: 'ai' } }
    );
    const ok4 = check(r4, { 'ai tutor 200': (r) => r.status === 200 });
    unexpectedErrors.add(!ok4);
  }

  sleep(1.5 + Math.random());
}
