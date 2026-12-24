#!/usr/bin/env node
/**
 * Generador de códigos TOTP (RFC 6238: HMAC-SHA1, 6 dígitos, paso 30 s) para los
 * usuarios demo del seeder (infra/seed/seed_demo.py).
 *
 * Secreto demo = Base32( SHA-256("codepath-demo-totp:" + username)[0..19] )
 *
 * Uso:
 *   node docs/local/totp-demo.js prof.demo1          -> código actual de ese usuario
 *   node docs/local/totp-demo.js prof.demo1 --watch  -> se refresca cada segundo
 *   node docs/local/totp-demo.js --secret JBSWY3DPEHPK3PXP   -> secreto Base32 arbitrario
 *                                                    (ej. el que muestra el alta 2FA de un usuario nuevo)
 *   node docs/local/totp-demo.js --selftest          -> valida contra el vector RFC 6238
 */
const crypto = require('crypto');

const ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';

function base32Encode(buf) {
  let bits = 0, value = 0, out = '';
  for (const byte of buf) {
    value = (value << 8) | byte;
    bits += 8;
    while (bits >= 5) {
      out += ALPHABET[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) out += ALPHABET[(value << (5 - bits)) & 31];
  return out;
}

function base32Decode(str) {
  const clean = str.replace(/=+$/, '').replace(/\s+/g, '').toUpperCase();
  let bits = 0, value = 0;
  const out = [];
  for (const ch of clean) {
    const idx = ALPHABET.indexOf(ch);
    if (idx < 0) throw new Error('Carácter Base32 inválido: ' + ch);
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 255);
      bits -= 8;
    }
  }
  return Buffer.from(out);
}

function demoSecret(username) {
  const digest = crypto.createHash('sha256').update('codepath-demo-totp:' + username).digest();
  return base32Encode(digest.subarray(0, 20));
}

function totp(secretB32, nowMs = Date.now(), digits = 6, period = 30) {
  const counter = Math.floor(nowMs / 1000 / period);
  const msg = Buffer.alloc(8);
  msg.writeBigUInt64BE(BigInt(counter));
  const h = crypto.createHmac('sha1', base32Decode(secretB32)).update(msg).digest();
  const offset = h[h.length - 1] & 0x0f;
  const bin = ((h[offset] & 0x7f) << 24) | (h[offset + 1] << 16) | (h[offset + 2] << 8) | h[offset + 3];
  return String(bin % 10 ** digits).padStart(digits, '0');
}

function secondsLeft(period = 30) {
  return period - (Math.floor(Date.now() / 1000) % period);
}

const args = process.argv.slice(2);
if (args.includes('--selftest')) {
  // Vector oficial RFC 6238 (SHA1, secreto ASCII "12345678901234567890", T=59s => 94287082 (8 díg.)
  const secret = base32Encode(Buffer.from('12345678901234567890'));
  const ok = totp(secret, 59_000, 8) === '94287082' && totp(secret, 1111111109_000, 8) === '07081804';
  console.log(ok ? 'SELFTEST OK (RFC 6238)' : 'SELFTEST FALLÓ');
  process.exit(ok ? 0 : 1);
}

let secret;
let label;
const si = args.indexOf('--secret');
if (si >= 0) {
  secret = args[si + 1];
  label = '(secreto manual)';
} else if (args[0] && !args[0].startsWith('--')) {
  secret = demoSecret(args[0]);
  label = args[0];
} else {
  console.error('Uso: node docs/local/totp-demo.js <username> [--watch] | --secret <BASE32> | --selftest');
  process.exit(2);
}

const print = () =>
  console.log(`${label}  TOTP=${totp(secret)}  (válido ~${secondsLeft()}s)   secreto=${secret}`);
print();
if (args.includes('--watch')) setInterval(print, 1000);
