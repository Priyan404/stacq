import { test } from 'node:test';
import assert from 'node:assert/strict';
import { Shelf } from './shelf.js';
import worker from './worker.js';
import { DatabaseSync } from 'node:sqlite';

/** Cloudflare's way of asking SQLite, over the one in Node. */
const sqlite = () => {
  const db = new DatabaseSync(':memory:');
  return { exec: (q, ...a) => { const s = db.prepare(q), rows = s.columns().length ? s.all(...a) : (s.run(...a), []); return { toArray: () => rows }; } };
};

const id = (n) => 'paper' + String(n).padStart(15, '0');
const at = (n) => new Date(Date.UTC(2027, 0, 1, 0, 0, n)).toISOString();
const doc = (n, more = {}) => ({
  name: 'projects/p/databases/(default)/documents/papers/' + id(n),
  fields: { note: { booleanValue: false }, subject: { stringValue: 'Maths ' + n }, code: { stringValue: '' }, course: { stringValue: 'All' }, sem: { integerValue: '1' }, type: { stringValue: 'CAT' }, year: { integerValue: '2025' }, size: { integerValue: '9' }, uid: { stringValue: 'u1' }, by: { stringValue: 'A' }, at: { timestampValue: at(n) }, ...more },
});
/** A database of some papers that counts what is read from it, and the object over it. */
function made(docs, kept = new Map()) {
  const sql = sqlite();
  const db = { docs: new Map(docs.map((d) => [d.name.split('/').pop(), d])), reads: 0, down: false, slow: 0 };
  globalThis.fetch = async (url, o = {}) => {
    url = String(url);
    if (!url.startsWith('http://db/')) return new Response(null, { status: 404 });
    if (db.slow) await new Promise((r) => setTimeout(r, db.slow));
    if (db.down) return new Response('{}', { status: 429 });
    const all = [...db.docs.values()];
    if (url.includes('/papers?')) {
      const from = Number(new URL(url).searchParams.get('pageToken') ?? 0), some = all.slice(from, from + 2);
      db.reads += some.length;
      return Response.json({ documents: some, ...(from + 2 < all.length && { nextPageToken: String(from + 2) }) });
    }
    if (url.endsWith(':runQuery')) {
      const q = JSON.parse(o.body).structuredQuery, than = q.where?.fieldFilter.value.timestampValue ?? '';
      const some = all.filter((d) => d.fields.at.timestampValue > than).sort((a, b) => (a.fields.at.timestampValue < b.fields.at.timestampValue ? -1 : 1));
      db.reads += Math.max(1, some.length);
      return Response.json(some.length ? some.map((document) => ({ document })) : [{ readTime: 'x' }]);
    }
    if (url.endsWith(':batchGet')) return Response.json(JSON.parse(o.body).documents.map((n) => { db.reads++; const d = db.docs.get(n.split('/').pop()); return d ? { found: d } : { missing: n }; }));
    return new Response('{}', { status: 404 });
  };
  const open = () => {
    const waits = [];
    const shelf = new Shelf({ waitUntil: (p) => waits.push(p), blockConcurrencyWhile: (f) => { shelfReady = f(); }, storage: {
      sql,
      async list() { return new Map([...kept].filter(([k]) => k.startsWith('p:'))); }, async get(k) { return kept.get(k); },
      async put(k, v) { for (const [a, b] of typeof k === 'string' ? [[k, v]] : Object.entries(k)) kept.set(a, structuredClone(b)); }, async delete(ks) { for (const k of ks) kept.delete(k); },
    } }, { PROJECT: 'p', DB: 'http://db' });
    shelf.ready = shelfReady;
    shelf.waits = waits;
    return shelf;
  };
  let shelfReady;
  return { db, kept, open };
}
const call = async (shelf, path) => { await shelf.ready; return shelf.fetch(new Request('https://shelf' + path, { headers: { Authorization: 'Bearer x' } })); };
const list = async (shelf, tag = '') => { const r = await call(shelf, '/list?tag=' + tag); return r.status === 200 ? r.json() : r.status; };

test('everyone gets the whole list for one reading of it', async () => {
  const { db, open } = made([1, 2, 3, 4, 5].map((n) => doc(n)));
  const shelf = open();
  db.slow = 20;
  const all = await Promise.all(Array.from({ length: 30 }, () => list(shelf)));
  assert.ok(all.every((l) => l.papers.length === 5 && l.papers[0].id === id(5) && !('off' in l.papers[0])));
  assert.equal(db.reads, 5);
  // Nothing is sent again to a phone that has it.
  assert.equal(await list(shelf, all[0].tag), 204);
  assert.equal(db.reads, 5);
  // And nothing is read again when Cloudflare starts it anew.
});
test('new papers come by themselves, also after a restart', async () => {
  const m = made([doc(1), doc(2)]);
  let shelf = m.open();
  const { tag } = await list(shelf);
  shelf = m.open();
  m.db.docs.set(id(3), doc(3));
  const l = await list(shelf, tag);
  assert.deepEqual(l.papers.map((p) => p.id), [id(3), id(2), id(1)]);
  assert.equal(m.db.reads, 3);
  assert.equal(await list(shelf, l.tag), 204);
  assert.equal(m.db.reads, 3);
});
test('a change is seen as soon as it is told of, and hidden papers are left out', async () => {
  const { db, open } = made([doc(1), doc(2), doc(3)]);
  const shelf = open();
  const { tag } = await list(shelf);
  db.docs.set(id(1), doc(1, { subject: { stringValue: 'Physics' } }));
  db.docs.set(id(2), doc(2, { flags: { integerValue: '3' } }));
  db.docs.delete(id(3));
  await call(shelf, `/told?ids=${id(1)},${id(2)},${id(3)}`);
  const l = await list(shelf, tag);
  assert.deepEqual(l.papers.map((p) => p.subject), ['Physics']);
  assert.deepEqual(await (await call(shelf, '/check?id=' + id(2))).json(), { uid: 'u1', off: true });
  assert.equal((await call(shelf, '/check?id=' + id(3))).status, 404);
});
test('a database that is down takes nothing away', async () => {
  const { db, open } = made([doc(1)]);
  db.down = true;
  const shelf = open();
  assert.equal(await list(shelf), 503);
  db.down = false;
  shelf.tried = 0;
  assert.equal((await list(shelf)).papers.length, 1);
  db.down = true;
  shelf.meta.whole = 1;
  shelf.tried = shelf.looked = 0;
  assert.equal((await list(shelf)).papers.length, 1);
  await Promise.all(shelf.waits);
  shelf.looked = 0;
  assert.equal((await list(shelf)).papers.length, 1);
});
test('what is told of while everything is read is not undone by it', async () => {
  const { db, open } = made([doc(1), doc(2), doc(3)]);
  const shelf = open();
  await list(shelf);
  shelf.meta.whole = 1;
  shelf.tried = 0;
  db.slow = 30;
  await list(shelf);
  db.docs.set(id(4), doc(4));
  db.docs.delete(id(1));
  await call(shelf, `/told?ids=${id(4)},${id(1)}`);
  await Promise.all(shelf.waits);
  assert.deepEqual((await list(shelf)).papers.map((p) => p.id), [id(4), id(3), id(2)]);
});

test('each student counts once, and only the uploader is told', async () => {
  const m = made([doc(1), doc(2), doc(3, { uid: { stringValue: 'u9' } }), doc(4, { hidden: { booleanValue: true } })]);
  let shelf = m.open();
  await list(shelf);
  const seen = async (who) => (await call(shelf, '/readers?who=' + who)).json();
  const reads = (who, ...n) => call(shelf, `/opened?who=${who}&ids=${n.map(id)}`);
  await reads('a', 1);
  await reads('a', 1, 2);
  await reads('b', 1, 4, 7);
  await reads('u1', 1, 2);
  assert.deepEqual(await seen('u1'), { students: 2, papers: { [id(1)]: 2, [id(2)]: 1 } });
  assert.deepEqual(await seen('u9'), { students: 0, papers: {} });
  // It is kept when Cloudflare starts it anew, and goes with the paper.
  shelf = m.open();
  await reads('a', 1);
  assert.equal((await seen('u1')).papers[id(1)], 2);
  m.db.docs.delete(id(1));
  await call(shelf, '/told?ids=' + id(1));
  assert.deepEqual(await seen('u1'), { students: 2, papers: { [id(2)]: 1 } });
  // No student can be read out of what is kept.
  assert.ok(shelf.sql.exec('SELECT k FROM opens').toArray().every((r) => /^(by:)?\w+ [0-9a-f]{24}$/.test(r.k)));
});

test('a file is only given out while its paper is there for everyone', async () => {
  const { db, open } = made([doc(1), doc(2, { hidden: { booleanValue: true } })]);
  const shelf = open();
  const now = Math.floor(Date.now() / 1000), enc = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
  const pass = (sub) => `Bearer ${enc({ alg: 'none' })}.${enc({ aud: 'p', iss: 'https://securetoken.google.com/p', sub, iat: now - 5, exp: now + 3600, email: 'a@ptuniv.edu.in', email_verified: true })}.`;
  const inner = globalThis.fetch;
  globalThis.fetch = async (url, o) => (String(url).startsWith('http://store/') ? new Response('%PDF-1.7 file', { headers: { 'Content-Length': '13' } }) : inner(url, o));
  const env = { PROJECT: 'p', LOCAL: 'yes', DB: 'http://db', S3: 'http://store/b', REGION: 'r', KEY_ID: 'k', B2_SECRET: 's', SHELF: { idFromName: (n) => n, get: () => ({ fetch: (u, o) => shelf.ready.then(() => shelf.fetch(new Request(u, o))) }) } };
  const get = async (path, sub = 'u2', method = 'GET') => (await worker.fetch(new Request('https://w' + path, { method, headers: { Authorization: pass(sub) } }), env)).status;
  assert.equal(await get('/f/u1/' + id(1)), 200);
  assert.equal(await get('/f/u1/' + id(2)), 404);
  assert.equal(await get('/f/u1/' + id(9)), 404);
  // Not under somebody else's name either, and its owner still sees it.
  assert.equal(await get('/f/u3/' + id(1)), 404);
  assert.equal(await get('/f/u1/' + id(2), 'u1'), 200);
  // Without the database nobody is kept from studying.
  db.down = true;
  assert.equal(await get('/f/u1/' + id(8)), 200);
  db.down = false;
  assert.equal(await get('/list'), 200);
  assert.equal(await get('/list?ids=' + id(1), 'u2', 'POST'), 200);
  assert.equal(await get('/list?ids=../x', 'u2', 'POST'), 400);
  assert.equal((await worker.fetch(new Request('https://w/list'), env)).status, 401);

  // Counting, through the front door.
  assert.equal(await get('/opened?ids=' + id(1), 'u2', 'POST'), 200);
  assert.equal(await get('/opened?ids=x', 'u2', 'POST'), 400);
  assert.equal((await worker.fetch(new Request('https://w/opened'), env)).status, 401);
  assert.equal((await (await worker.fetch(new Request('https://w/opened', { headers: { Authorization: pass('u1') } }), env)).json()).students, 1);

  // A shared link says which paper it is and nothing of who shared it, to anyone.
  const link = async (path, agent = 'Android') => { const r = await worker.fetch(new Request('https://w' + path, { headers: { 'User-Agent': agent } }), env); return [r.status, await r.text()]; };
  db.docs.set(id(5), doc(5, { subject: { stringValue: '<b>"Maths" & more' } }));
  await call(shelf, '/told?ids=' + id(5));
  const [ok, html] = await link('/p/' + id(5));
  assert.ok(ok === 200 && html.includes('&#60;b&#62;&#34;Maths&#34; &#38; more') && !html.includes('<b>'));
  assert.ok(html.includes('CAT 2025') && html.includes('intent://p/' + id(5)) && html.includes('/Stacq.apk') && !/u1|%PDF|store/.test(html));
  for (const n of [2, 9]) assert.ok((await link('/p/' + id(n)))[1].includes('A paper on Stacq'));
  assert.ok((await link('/p/' + id(5), 'iPhone'))[1].includes('Not on iPhone yet'));
  assert.ok((await link('/'))[1].includes('Download Stacq'));
  assert.equal((await link('/p/../x'))[0], 404);
  assert.equal(JSON.parse((await link('/.well-known/assetlinks.json'))[1])[0].target.package_name, 'com.stacq.ptu');
});
