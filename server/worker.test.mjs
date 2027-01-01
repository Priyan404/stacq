import { test, before } from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync, createSign } from 'node:crypto';
import { student, signature } from './worker.js';

const { publicKey, privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
const other = generateKeyPairSync('rsa', { modulusLength: 2048 });
const env = { PROJECT: 'stacq-00', CERTS: 'data:application/json,' + encodeURIComponent(JSON.stringify({ keys: [{ ...publicKey.export({ format: 'jwk' }), kid: 'k' }] })) };
const now = Math.floor(Date.now() / 1000);
const enc = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
const token = (claims = {}, head = {}, key = privateKey) => {
  const b = enc({ alg: 'RS256', kid: 'k', ...head }) + '.' + enc({ aud: 'stacq-00', iss: 'https://securetoken.google.com/stacq-00', sub: 'u1', iat: now - 5, exp: now + 3600, email: 'a@ptuniv.edu.in', email_verified: true, ...claims });
  return 'Bearer ' + b + '.' + createSign('RSA-SHA256').update(b).sign(key).toString('base64url');
};

test('a real college token is accepted', async () => assert.equal(await student(token(), env), 'u1'));
test('everything else is refused', async () => {
  const bad = [null, '', 'Bearer x', token({ email: 'a@gmail.com' }), token({ email: 'a@ptuniv.edu.in.evil.com' }), token({ email_verified: false }), token({ exp: now - 1 }),
    token({ aud: 'other' }), token({ iss: 'https://securetoken.google.com/other' }), token({ sub: '' }), token({}, { alg: 'none' }), token({}, { alg: 'HS256' }), token({}, { kid: 'z' }),
    token({}, {}, other.privateKey), token().replace(/\.[^.]*$/, '.')];
  for (const t of bad) assert.equal(await student(t, env), null, String(t).slice(0, 60));
});
test('storage signatures match an independent implementation', { skip: !process.env.AWS4 }, async () => {
  const { createRequire } = await import('node:module');
  const aws4 = createRequire(process.env.AWS4)('aws4');
  const e = { KEY_ID: 'AKID', B2_SECRET: 'secret', REGION: 'us-east-005' };
  const o = aws4.sign({ host: 's3.example.com', path: '/bucket/u/a.pdf', method: 'PUT', service: 's3', region: e.REGION, headers: { 'X-Amz-Date': '20270101T000000Z', 'X-Amz-Content-Sha256': 'UNSIGNED-PAYLOAD' } }, { accessKeyId: 'AKID', secretAccessKey: 'secret' });
  assert.equal(await signature(e, 'PUT', 'https://s3.example.com/bucket/u/a.pdf', '20270101T000000Z'), o.headers.Authorization);
});
