import { test, before } from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync, createSign } from 'node:crypto';
import worker, { student, signature } from './worker.js';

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

// The database and the storage, as far as these tests need them.
const ID = 'abcdefghij0123456789';
const site = { ...env, SITE: 'https://admin.example', DB: 'http://db', S3: 'http://store/b', REGION: 'r', KEY_ID: 'k', B2_SECRET: 's' };
const google = (claims = {}) => token({ auth_time: now - 60, firebase: { sign_in_provider: 'google.com' }, ...claims });
const real = globalThis.fetch;
async function ask(method, path, pass, { lists = [], origin } = {}) {
  const did = [];
  globalThis.fetch = async (url, o = {}) => {
    url = String(url);
    if (url.startsWith('http://db/')) return new Response('{}', { status: lists.includes(url.split('/documents/')[1]) ? 200 : 404 });
    if (url.startsWith('http://store/')) { did.push(o.method + ' ' + new URL(url).pathname); return new Response(null, { status: o.method === 'GET' ? 404 : 200 }); }
    return real(url, o);
  };
  try {
    const body = method === 'PUT' ? '%PDF-1.7 test' : undefined;
    const r = await worker.fetch(new Request('https://w' + path, { method, body, headers: { ...(pass && { Authorization: pass }), ...(origin && { Origin: origin }), ...(body && { 'Content-Length': String(body.length) }) } }), site);
    return { status: r.status, cors: r.headers.get('Access-Control-Allow-Origin'), did };
  } finally { globalThis.fetch = real; }
}
test('only the owner and whoever runs Stacq delete a file', async () => {
  const lists = ['admins/boss'], path = '/f/u1/' + ID;
  assert.equal((await ask('DELETE', path, token())).status, 200);
  const r = await ask('DELETE', path, google({ sub: 'boss' }), { lists });
  assert.equal(r.status, 200);
  assert.deepEqual(r.did, ['DELETE /b/u1/' + ID + '.jpg', 'DELETE /b/u1/' + ID + '.pdf']);
  for (const p of [google({ sub: 'u2' }), token({ sub: 'boss' }), google({ sub: 'boss', auth_time: now - 50000 }), google({ sub: 'boss', firebase: { sign_in_provider: 'password' } })]) {
    const no = await ask('DELETE', path, p, { lists });
    assert.equal(no.status, 403);
    assert.deepEqual(no.did, []);
  }
  // Running Stacq is no right to put files under another name.
  assert.equal((await ask('PUT', path, google({ sub: 'boss' }), { lists })).status, 403);
});
test('a blocked student cannot upload', async () => {
  const path = '/f/u1/' + ID;
  assert.equal((await ask('PUT', path, token(), { lists: ['blocked/u1'] })).status, 403);
  assert.equal((await ask('PUT', path, token())).status, 201);
});
test('only the admin site may ask from a web page', async () => {
  const path = '/f/u1/' + ID;
  assert.equal((await ask('GET', path, token(), { origin: 'https://admin.example' })).cors, 'https://admin.example');
  assert.equal((await ask('OPTIONS', path, null, { origin: 'https://admin.example' })).status, 204);
  assert.equal((await ask('GET', path, token(), { origin: 'https://evil.example' })).cors, null);
  assert.equal((await ask('GET', path, token())).cors, null);
});

test('a file is fetched from storage once, and parts are cut from the copy', async () => {
  const kept = new Map(), got = [], waits = [], path = '/f/u1/' + ID, file = '%PDF-1.7 a whole file';
  globalThis.caches = { default: {
    async match(q) {
      const all = kept.get(q.url), part = q.headers.get('Range')?.match(/bytes=(\d+)-(\d*)/);
      if (all === undefined) return undefined;
      const body = part ? all.slice(+part[1], part[2] ? +part[2] + 1 : undefined) : all;
      return new Response(body, { status: part ? 206 : 200, headers: { 'Content-Length': String(body.length), 'Cache-Control': 'public' } });
    },
    async put(key, r) { kept.set(key, await r.text()); },
    async delete(key) { return kept.delete(key); },
  } };
  globalThis.fetch = async (url, o = {}) => {
    url = String(url);
    if (!url.startsWith('http://store/')) return url.startsWith('http://db/') ? new Response('{}', { status: 404 }) : real(url, o);
    got.push(o.method + (o.headers.Range ? ' ' + o.headers.Range : ''));
    const body = o.headers.Range ? file.slice(0, 5) : file;
    return o.method === 'GET' ? new Response(body, { status: o.headers.Range ? 206 : 200, headers: { 'Content-Length': String(body.length) } }) : new Response(null);
  };
  const call = async (method, pass, range) => {
    const r = await worker.fetch(new Request('https://w' + path, { method, headers: { ...(pass && { Authorization: pass }), ...(range && { Range: range }) } }), site, { waitUntil: (p) => waits.push(p) });
    const text = await r.text();
    await Promise.all(waits);
    return [r.status, text, r.headers.get('Cache-Control')];
  };
  try {
    assert.deepEqual(await call('GET', token(), 'bytes=3-7'), [206, '%PDF-', 'private, no-store']);
    assert.equal(kept.size, 0);
    assert.deepEqual(await call('GET', token()), [200, file, 'private, no-store']);
    assert.equal(kept.size, 1);
    assert.deepEqual(await call('GET', token({ sub: 'u2' })), [200, file, 'private, no-store']);
    assert.deepEqual(await call('GET', token(), 'bytes=5-7'), [206, '1.7', 'private, no-store']);
    assert.deepEqual(got, ['GET bytes=3-7', 'GET']);
    // Asking for the beginning brings the rest nearer too.
    kept.clear();
    assert.equal((await call('GET', token(), 'bytes=0-4'))[0], 206);
    assert.equal(kept.size, 1);
    // The copy is no way around signing in, and goes when the file does.
    assert.equal((await call('GET', null))[0], 401);
    assert.equal((await call('GET', token({ email: 'a@gmail.com' })))[0], 401);
    assert.equal((await call('DELETE', token()))[0], 200);
    assert.equal(kept.size, 0);
  } finally { globalThis.fetch = real; delete globalThis.caches; }
});
