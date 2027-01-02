// Stands between the app and the private Backblaze bucket. Every request must
// carry a Firebase sign-in from a verified college account.
//   GET    /f/{uid}/{id}   any student, while the paper is listed and not hidden
//   PUT    /f/{uid}/{id}   only that uid, PDF, once
//   DELETE /f/{uid}/{id}   only that uid or whoever runs Stacq, takes the picture too
//   GET, PUT /t/{uid}/{id} the same, for the small picture of its first page
//   GET    /list           every paper, as one shared list (shelf.js)
//   POST   /list?ids=a,b   these changed, look at them again
//   POST   /opened?ids=a,b this student read these papers; each counts once
//   GET    /opened         how many students read what the one asking has shared
// And without a sign-in:
//   GET    /p/{id}         the page behind a shared link, for phones without the app (page.js)
// The newest app lies beside this as plain files: /Stacq.apk and /stacq.json.
import { page, proof } from './page.js';
export { Shelf } from './shelf.js';

const KINDS = {
  f: { max: 25_000_000, end: 'pdf', type: 'application/pdf', starts: (b) => new TextDecoder().decode(b.slice(0, 5)) === '%PDF-', keep: 'private, no-store' },
  t: { max: 400_000, end: 'jpg', type: 'image/jpeg', starts: (b) => new Uint8Array(b)[0] === 0xff && new Uint8Array(b)[1] === 0xd8, keep: 'private, max-age=31536000' },
};
const COLLEGE = /^[^@]+@ptuniv\.edu\.in$/i;
const CERTS = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const text = new TextEncoder();
const reply = (status, message) => new Response(message, { status });

export default {
  async fetch(request, env, ctx) {
    // The admin site is the only web page that may ask.
    const from = request.headers.get('Origin');
    if (!from || !env.SITE || from !== env.SITE) return answer(request, env, ctx);
    const cors = { 'Access-Control-Allow-Origin': env.SITE, 'Access-Control-Allow-Headers': 'Authorization', 'Access-Control-Allow-Methods': 'GET, POST, DELETE', 'Access-Control-Max-Age': '86400', Vary: 'Origin' };
    if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers: cors });
    const r = await answer(request, env, ctx);
    const out = new Response(r.body, r);
    for (const k in cors) out.headers.set(k, cors[k]);
    return out;
  },
};

// Storage is in America and the students are not, so each Cloudflare location keeps what was asked for there. Who may read is settled before this is looked at.
const KEEP = 7 * 86400;
const near = () => globalThis.caches?.default;
const slot = (name, uid, id) => `https://files.stacq.app/${name}/${uid}/${id}`;
const keep = (ctx, key, body, size, type) => {
  if (!near() || !ctx || !size) return;
  // Its length has to be known for parts to be cut from it.
  if (body.pipeThrough && globalThis.FixedLengthStream) body = body.pipeThrough(new FixedLengthStream(size));
  ctx.waitUntil(near().put(key, new Response(body, { headers: { 'Content-Type': type, 'Content-Length': String(size), 'Cache-Control': `public, max-age=${KEEP}` } })).catch((e) => console.error('keep', e.message)));
};
const passed = (r, kind, from) => {
  const headers = { 'Content-Type': kind.type, 'X-Content-Type-Options': 'nosniff', 'Cache-Control': kind.keep, 'X-From': from };
  for (const h of ['Content-Length', 'Content-Range']) if (r.headers.get(h)) headers[h] = r.headers.get(h);
  return new Response(r.body, { status: r.status, headers });
};

/** The page of a shared link. Which paper it is comes from the shared list; the paper itself stays behind the sign-in. */
async function link(request, env, id) {
  const { origin } = new URL(request.url);
  const [about, app] = await Promise.all([
    id && env.SHELF ? shelf(env, '/about?id=' + id, '').then((r) => (r.ok ? r.json() : null)).catch(() => null) : null,
    env.ASSETS ? env.ASSETS.fetch(new Request(origin + '/stacq.json')).then((r) => (r.ok ? r.json() : null)).catch(() => null) : null,
  ]);
  return page(origin, id, about, app, request.headers.get('User-Agent') ?? '');
}

/** Counts a student who read a paper, or tells an uploader how many did. */
async function opened(request, env) {
  const who = await claims(request.headers.get('Authorization'), env);
  if (!who) return reply(401, 'Sign in with a college account');
  if (!env.SHELF) return reply(503, 'Not counted now');
  const me = encodeURIComponent(who.sub);
  try {
    if (request.method === 'GET') return await shelf(env, '/readers?who=' + me, '');
    if (request.method !== 'POST') return reply(405, 'Not allowed');
    const ids = [...new Set((new URL(request.url).searchParams.get('ids') ?? '').split(','))];
    if (ids.length > 50 || !ids.every((x) => /^[A-Za-z0-9]{20}$/.test(x))) return reply(400, 'Which papers?');
    if (env.UPLOADS && !(await env.UPLOADS.limit({ key: `${who.sub}:opened` })).success) return reply(429, 'Slow down');
    return await shelf(env, `/opened?who=${me}&ids=${ids.join()}`, '');
  } catch (e) {
    console.error('opened', e.message);
    return reply(503, 'Not counted now');
  }
}

const shelf = (env, path, pass) => env.SHELF.get(env.SHELF.idFromName('papers'), { locationHint: 'apac' }).fetch('https://shelf' + path, { headers: { Authorization: pass } });

/** Papers known to be open to everyone, for a few minutes, so that reading one does not ask for each part of it. */
const seen = new Map();
/** Whether this student may read a file: it is listed and not hidden, or it is their own, or they run Stacq. */
async function shown(uid, id, who, pass, env) {
  if (who.sub === uid || !env.SHELF) return true;
  if (seen.get(uid + id) > Date.now()) return true;
  let r;
  try {
    r = await shelf(env, '/check?id=' + id, pass);
  } catch (e) {
    console.error('check', e.message);
  }
  // Without an answer nobody is kept from studying.
  if (!r || (!r.ok && r.status !== 404)) return true;
  const p = r.ok ? await r.json() : null;
  if (p?.uid === uid && !p.off) {
    if (seen.size > 5000) seen.clear();
    seen.set(uid + id, Date.now() + 5 * 60_000);
    return true;
  }
  return !!p?.off && p.uid === uid && runs(who, pass, env);
}

/** The shared list, or a word that some of it changed. */
async function listing(request, env) {
  const pass = request.headers.get('Authorization'), who = await claims(pass, env);
  if (!who) return reply(401, 'Sign in with a college account');
  if (!env.SHELF) return reply(503, 'No list here');
  const ask = new URL(request.url).searchParams;
  try {
    if (request.method === 'GET') return await shelf(env, '/list?tag=' + encodeURIComponent(ask.get('tag') ?? ''), pass);
    if (request.method !== 'POST') return reply(405, 'Not allowed');
    const ids = [...new Set((ask.get('ids') ?? '').split(','))];
    if (ids.length > 50 || !ids.every((x) => /^[A-Za-z0-9]{20}$/.test(x))) return reply(400, 'Which papers?');
    if (env.UPLOADS && !(await env.UPLOADS.limit({ key: `${who.sub}:list` })).success) return reply(429, 'Slow down');
    for (const k of seen.keys()) if (ids.includes(k.slice(-20))) seen.delete(k);
    return await shelf(env, '/told?ids=' + ids.join(), pass);
  } catch (e) {
    console.error('list', e.message);
    return reply(503, 'No list now');
  }
}

async function answer(request, env, ctx) {
  const at = new URL(request.url).pathname;
  if (at === '/health') return health(env);
  if (at === '/list') return listing(request, env);
  if (at === '/opened') return opened(request, env);
  if (at === '/.well-known/assetlinks.json') return proof();
  const shared = at.match(/^\/(?:p\/([A-Za-z0-9]{20})\/?)?$/);
  if (shared && (request.method === 'GET' || request.method === 'HEAD')) return link(request, env, shared[1] ?? '');
  const path = at.match(/^\/([ft])\/([A-Za-z0-9]{1,128})\/([A-Za-z0-9]{20})$/);
  if (!path) return reply(404, 'Not found');
  const [, name, uid, id] = path;
  const kind = KINDS[name];

  const pass = request.headers.get('Authorization');
  const who = await claims(pass, env);
  if (!who) return reply(401, 'Sign in with a college account');
  const user = who.sub;
  const method = request.method;
  if (method !== 'GET' && user !== uid && !(method === 'DELETE' && name === 'f' && (await runs(who, pass, env)))) return reply(403, 'Not yours');

  const url = `${env.S3}/${uid}/${id}.${kind.end}`;
  if (method === 'GET') {
    const part = request.headers.get('Range')?.match(/^bytes=\d+-\d*$/)?.[0];
    const some = part ? { Range: part } : {};
    const key = slot(name, uid, id);
    // Asked at the same time, so nobody waits longer for it.
    const may = shown(uid, id, who, pass, env);
    const here = await near()?.match(new Request(key, { headers: some }));
    const file = here ?? (await signed(env, 'GET', url, undefined, some));
    if (!(await may)) {
      await file.body?.cancel();
      return reply(404, 'Not found');
    }
    if (here) return passed(here, kind, 'near');
    if (file.status === 404) return reply(404, 'Not found');
    if (!file.ok) return failed('get', file);
    const size = Number(file.headers.get('Content-Length'));
    // Only whole files are kept; a part of one is then cut from it. Someone asking for the beginning is about to open it.
    if (near() && ctx && part?.startsWith('bytes=0-')) ctx.waitUntil(signed(env, 'GET', url).then((all) => all.ok && keep(ctx, key, all.body, Number(all.headers.get('Content-Length')), kind.type)).catch(() => {}));
    if (file.status !== 200 || !near() || !ctx || !size) return passed(file, kind, 'far');
    const [out, copy] = file.body.tee();
    keep(ctx, key, copy, size, kind.type);
    return passed(new Response(out, file), kind, 'far');
  }
  if (method === 'DELETE' && name === 'f') {
    await Promise.all(['f', 't'].map((k) => near()?.delete(slot(k, uid, id))));
    await signed(env, 'DELETE', `${env.S3}/${uid}/${id}.jpg`);
    const gone = await signed(env, 'DELETE', url);
    seen.delete(uid + id);
    // The listing went first, so the shared list drops it too.
    if (env.SHELF && ctx) ctx.waitUntil(shelf(env, '/told?ids=' + id, pass).catch((e) => console.error('told', e.message)));
    return gone.ok || gone.status === 404 ? reply(200, 'Deleted') : failed('delete', gone);
  }
  if (method === 'PUT') {
    const size = Number(request.headers.get('Content-Length'));
    if (!Number.isInteger(size) || size < 8) return reply(411, 'Size needed');
    if (size > kind.max) return reply(413, 'Too large');
    if (name === 'f' && (await listed('blocked', user, pass, env)) === true) return reply(403, 'Blocked');
    if (env.UPLOADS && !(await env.UPLOADS.limit({ key: `${user}:${name}` })).success) return reply(429, 'Slow down');
    // A shared file never changes under the people reading it.
    // Not HEAD: Cloudflare turns that into GET for PDFs, which breaks the signature.
    const there = await signed(env, 'GET', url);
    if (there.ok || there.status === 404) await there.body?.cancel();
    if (there.ok) return reply(409, 'Already there');
    if (there.status !== 404) return failed('look', there);
    if (size > WHOLE && globalThis.FixedLengthStream) return through(request.body, size, kind, url, env);
    const body = await request.arrayBuffer();
    if (body.byteLength !== size) return reply(400, 'Incomplete');
    if (!kind.starts(body)) return reply(415, 'Wrong kind of file');
    // Backblaze answers "busy" now and then and expects to be asked again.
    let put;
    for (let i = 0; i < 4; i++) {
      if (i) await new Promise((r) => setTimeout(r, 300 * 2 ** i));
      put = await signed(env, 'PUT', url, body, { 'Content-Type': kind.type });
      if (put.status < 500) break;
      if (i < 3) await put.body?.cancel();
    }
    if (!put.ok) return failed('put', put);
    keep(ctx, slot(name, uid, id), body, size, kind.type);
    return reply(201, 'Saved');
  }
  return reply(405, 'Not allowed');
}

/** Above this a file is passed on as it arrives: several large ones at once would not fit in memory. */
const WHOLE = 5_000_000;
async function through(from, size, kind, url, env) {
  const reader = from.getReader();
  let first = new Uint8Array();
  while (first.length < 8) {
    const { value, done } = await reader.read();
    if (done) return reply(400, 'Incomplete');
    const both = new Uint8Array(first.length + value.length);
    both.set(first);
    both.set(value, first.length);
    first = both;
  }
  if (!kind.starts(first.buffer)) {
    await reader.cancel();
    return reply(415, 'Wrong kind of file');
  }
  reader.releaseLock();
  // Cuts the connection to storage off if less arrives than was announced, so no half file is ever stored.
  const { readable, writable } = new FixedLengthStream(size);
  const sent = (async () => {
    const w = writable.getWriter();
    await w.write(first);
    w.releaseLock();
    await from.pipeTo(writable);
  })();
  const [put, all] = await Promise.allSettled([signed(env, 'PUT', url, readable, { 'Content-Type': kind.type }), sent]);
  if (put.status === 'fulfilled' && put.value.ok) return reply(201, 'Saved');
  if (put.status === 'fulfilled') return failed('put', put.value);
  console.error('through', put.reason?.message, all.reason?.message);
  return reply(503, 'Interrupted');
}

/** Whether a student is in a list of the database. Asked with their own sign-in, so the worker needs no key of its own. Null if it cannot tell. */
async function listed(list, uid, pass, env) {
  try {
    const r = await fetch(`${env.DB ?? 'https://firestore.googleapis.com/v1'}/projects/${env.PROJECT}/databases/(default)/documents/${list}/${uid}`, { headers: { Authorization: pass } });
    await r.body?.cancel();
    return r.status === 200 ? true : r.status === 404 ? false : null;
  } catch {
    return null;
  }
}

/** The same test as boss() in firestore.rules. */
const runs = async (who, pass, env) =>
  who.firebase?.sign_in_provider === 'google.com' && Date.now() / 1000 - who.auth_time < 43200 && (await listed('admins', who.sub, pass, env)) === true;

/** Says whether storage answers, and Backblaze's own error name if not. Reveals no keys or files. */
async function health(env) {
  const t0 = Date.now();
  const r = await signed(env, 'GET', `${env.S3}/health/${crypto.randomUUID()}.pdf`);
  const code = (await r.text()).match(/<Code>(\w+)<\/Code>/)?.[1] ?? 'none';
  const far = Date.now() - t0;
  // Whether this location keeps things, and how much nearer it is.
  const probe = 'https://files.stacq.app/health', t1 = Date.now(), kept = await near()?.match(new Request(probe, { headers: { Range: 'bytes=2-5' } }));
  const cut = kept && (await kept.text()), close = Date.now() - t1;
  if (!kept) await near()?.put(probe, new Response('0123456789', { headers: { 'Content-Length': '10', 'Cache-Control': 'public, max-age=600' } }));
  // What the key may do, as Backblaze itself tells it.
  let key = {};
  try {
    const a = await fetch('https://api.backblazeb2.com/b2api/v3/b2_authorize_account', { headers: { Authorization: 'Basic ' + btoa(env.KEY_ID + ':' + env.B2_SECRET) } });
    const s = (await a.json()).apiInfo?.storageApi;
    if (s) key = { read: s.capabilities.includes('readFiles'), write: s.capabilities.includes('writeFiles'), delete: s.capabilities.includes('deleteFiles'), bucket: !s.bucketName || env.S3.endsWith('/' + s.bucketName), prefix: !!s.namePrefix, region: s.s3ApiUrl === new URL(env.S3).origin };
    else key = { status: a.status };
  } catch { key = { status: 0 }; }
  let list = null;
  try { list = await (await shelf(env, '/state', '')).json(); } catch { /* not there */ }
  return Response.json({ list, storage: r.status === 404 && code === 'NoSuchKey' ? 'ok' : 'failing', status: r.status, code, key, near: { kept: !!kept, part: kept ? `${kept.status} ${cut}` : '', ms: close, far } });
}

async function failed(what, response) {
  const said = await response.text();
  console.error(what, response.status, said.slice(0, 300));
  return reply(502, `${what} ${response.status} ${said.match(/<Code>(\w+)<\/Code>/)?.[1] ?? ''}`.trim());
}

// ---- Who is asking ----

let certs = { keys: [], until: 0 };

const bytes = (s) => Uint8Array.from(atob(s.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0));

/** The uid of a verified college account, or null. */
export const student = async (header, env, now) => (await claims(header, env, now))?.sub ?? null;

/** What the sign-in of a verified college account says, or null. */
export async function claims(header, env, now = Date.now() / 1000) {
  try {
    const [head, body, sign] = header.match(/^Bearer ([\w-]+)\.([\w-]+)\.([\w-]*)$/).slice(1);
    const h = JSON.parse(new TextDecoder().decode(bytes(head)));
    const t = JSON.parse(new TextDecoder().decode(bytes(body)));
    if (t.aud !== env.PROJECT || t.iss !== `https://securetoken.google.com/${env.PROJECT}`) return null;
    if (!(t.exp > now) || !(t.iat <= now + 300) || typeof t.sub !== 'string' || !t.sub) return null;
    if (t.email_verified !== true || !COLLEGE.test(t.email)) return null;
    // Only for tests on this computer; the deployed worker never has LOCAL.
    if (env.LOCAL === 'yes' && h.alg === 'none') return t;
    if (h.alg !== 'RS256') return null;
    if (certs.until < now || !certs.keys.some((k) => k.kid === h.kid)) {
      const r = await fetch(env.CERTS ?? CERTS);
      const age = Number(r.headers.get('Cache-Control')?.match(/max-age=(\d+)/)?.[1] ?? 600);
      certs = { keys: (await r.json()).keys, until: now + age };
    }
    const jwk = certs.keys.find((k) => k.kid === h.kid);
    if (!jwk) return null;
    const algo = { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' };
    const key = await crypto.subtle.importKey('jwk', { kty: jwk.kty, n: jwk.n, e: jwk.e }, algo, false, ['verify']);
    return (await crypto.subtle.verify(algo, key, bytes(sign), text.encode(`${head}.${body}`))) ? t : null;
  } catch {
    return null;
  }
}

// ---- Amazon's request signing, which Backblaze also uses ----

const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, '0')).join('');
const sha = async (s) => hex(await crypto.subtle.digest('SHA-256', text.encode(s)));
async function hmac(key, s) {
  const k = await crypto.subtle.importKey('raw', typeof key === 'string' ? text.encode(key) : key, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return crypto.subtle.sign('HMAC', k, text.encode(s));
}

export async function signature(env, method, url, stamp) {
  const { host, pathname } = new URL(url);
  const day = stamp.slice(0, 8);
  const names = 'host;x-amz-content-sha256;x-amz-date';
  const request = `${method}\n${pathname}\n\nhost:${host}\nx-amz-content-sha256:UNSIGNED-PAYLOAD\nx-amz-date:${stamp}\n\n${names}\nUNSIGNED-PAYLOAD`;
  const scope = `${day}/${env.REGION}/s3/aws4_request`;
  let key = `AWS4${env.B2_SECRET}`;
  for (const part of [day, env.REGION, 's3', 'aws4_request']) key = await hmac(key, part);
  const sign = hex(await hmac(key, `AWS4-HMAC-SHA256\n${stamp}\n${scope}\n${await sha(request)}`));
  return `AWS4-HMAC-SHA256 Credential=${env.KEY_ID}/${scope}, SignedHeaders=${names}, Signature=${sign}`;
}

async function signed(env, method, url, body, headers = {}) {
  const stamp = new Date().toISOString().replace(/[-:]|\.\d{3}/g, '');
  return fetch(url, {
    method, body,
    // Never an old answer from Cloudflare's cache.
    cache: 'no-store',
    headers: { ...headers, 'x-amz-date': stamp, 'x-amz-content-sha256': 'UNSIGNED-PAYLOAD', Authorization: await signature(env, method, url, stamp) },
  });
}
