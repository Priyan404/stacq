// The one list of papers that every phone reads, so that they do not each read the whole database.
// There is a single one of these in the world. It reads the database with the sign-in of whoever is asking, and never writes to it.
const WHOLE = 12 * 3600_000; // How often everything is read again, to notice what nobody told of.
const LOOK = 2 * 60_000; // How often it asks for papers shared since.
const AGAIN = 60_000; // How long it waits after a failed try.
const DOUBTS = 3; // As in the app: this many reports put a paper out of sight.

/** A paper as the phones want it, or null if it is not a whole one. [off] is out of sight. */
export function row(d) {
  try {
    const f = d.fields, s = (k) => f[k].stringValue, n = (k) => Number(f[k].integerValue);
    const p = {
      id: d.name.split('/').pop(), note: f.note.booleanValue === true, subject: s('subject'), code: s('code'), course: s('course'), sem: n('sem'), type: s('type'), year: n('year'),
      size: n('size'), uid: s('uid'), by: s('by'), at: Date.parse(f.at.timestampValue), unit: f.unit?.stringValue ?? '',
      off: f.hidden?.booleanValue === true || Number(f.flags?.integerValue ?? 0) >= DOUBTS,
    };
    return Object.values(p).some((v) => v === undefined || Number.isNaN(v)) ? null : p;
  } catch {
    return null;
  }
}

export class Shelf {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.store = ctx.storage;
    this.root = `projects/${env.PROJECT}/databases/(default)/documents`;
    this.looked = 0;
    this.tried = 0;
    this.doing = new Map();
    /** Ids that were asked for and are not there. */
    this.none = new Map();
    /** Told of while everything was being read, so what was read then may be older. */
    this.told = null;
    // Who has read what, only as a word made from both, so that nobody's reading can be listed. And the sums, for papers and for uploaders.
    this.sql = ctx.storage.sql;
    this.sql?.exec('CREATE TABLE IF NOT EXISTS opens (k TEXT PRIMARY KEY) WITHOUT ROWID');
    this.sql?.exec('CREATE TABLE IF NOT EXISTS sums (k TEXT PRIMARY KEY, n INTEGER NOT NULL) WITHOUT ROWID');
    ctx.blockConcurrencyWhile(async () => {
      this.papers = new Map([...(await this.store.list({ prefix: 'p:' }))].map(([k, v]) => [k.slice(2), v]));
      this.meta = (await this.store.get('meta')) ?? { whole: 0, seen: '', tag: '' };
    });
  }

  async fetch(request) {
    const url = new URL(request.url), pass = request.headers.get('Authorization');
    if (url.pathname === '/state') return Response.json({ papers: this.papers.size, whole: this.meta.whole });
    if (url.pathname === '/about') return this.about(url.searchParams.get('id'));
    if (url.pathname === '/opened') return this.opened(url.searchParams.get('ids').split(','), url.searchParams.get('who'));
    if (url.pathname === '/readers') return this.readers(url.searchParams.get('who'));
    if (url.pathname === '/check') return this.check(url.searchParams.get('id'), pass);
    if (url.pathname === '/told') {
      await this.read(url.searchParams.get('ids').split(','), pass);
      return new Response('Thanks');
    }
    try {
      await this.fresh(pass);
    } catch (e) {
      console.error('list', e.message);
      if (!this.meta.whole) return new Response('No list yet', { status: 503 });
    }
    if (url.searchParams.get('tag') === this.meta.tag) return new Response(null, { status: 204 });
    this.body ??= `{"tag":${JSON.stringify(this.meta.tag)},"papers":[${[...this.papers.values()].filter((p) => !p.off).sort((a, b) => b.at - a.at).map((p) => JSON.stringify(p, (k, v) => (k === 'off' ? undefined : v))).join()}]}`;
    return new Response(this.body, { headers: { 'Content-Type': 'application/json' } });
  }

  /** However many ask at once, the work is done once. */
  once(what, work) {
    if (!this.doing.has(what)) this.doing.set(what, work().finally(() => this.doing.delete(what)));
    return this.doing.get(what);
  }

  async fresh(pass) {
    const now = Date.now();
    if (now - this.meta.whole > WHOLE && (now - this.tried > AGAIN || this.doing.has('whole'))) {
      this.tried = now;
      const work = this.once('whole', () => this.whole(pass));
      // Only the very first has to wait for it.
      if (!this.meta.whole) return work;
      this.ctx.waitUntil(work.catch((e) => console.error('whole', e.message)));
    }
    if (!this.meta.whole) throw new Error('not read yet');
    if (now - this.looked > LOOK || this.doing.has('new')) await this.once('new', () => this.since(pass));
  }

  async ask(path, pass, body) {
    const r = await fetch(`${this.env.DB ?? 'https://firestore.googleapis.com/v1'}/${this.root}${path}`, { method: body ? 'POST' : 'GET', headers: { Authorization: pass, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) });
    if (!r.ok) {
      await r.body?.cancel();
      throw new Error(`database ${r.status}`);
    }
    return r.json();
  }

  async whole(pass) {
    this.told = new Set();
    try {
      const all = new Map();
      let page = '', seen = '';
      do {
        const r = await this.ask(`/papers?pageSize=300${page && '&pageToken=' + encodeURIComponent(page)}`, pass);
        for (const d of r.documents ?? []) {
          const p = row(d);
          if (!p) continue;
          all.set(p.id, p);
          if (d.fields.at.timestampValue > seen) seen = d.fields.at.timestampValue;
        }
        page = r.nextPageToken ?? '';
      } while (page);
      const gone = [...this.papers.keys()].filter((id) => !all.has(id) && !this.told.has(id));
      await this.set([...all.values()].filter((p) => !this.told.has(p.id)), gone, { whole: Date.now(), seen: seen > this.meta.seen ? seen : this.meta.seen });
      this.looked = Date.now();
    } finally {
      this.told = null;
    }
  }

  async since(pass) {
    this.looked = Date.now();
    const where = this.meta.seen && { where: { fieldFilter: { field: { fieldPath: 'at' }, op: 'GREATER_THAN', value: { timestampValue: this.meta.seen } } } };
    const r = await this.ask(':runQuery', pass, { structuredQuery: { from: [{ collectionId: 'papers' }], ...where, orderBy: [{ field: { fieldPath: 'at' } }], limit: 300 } });
    const docs = r.map((x) => x.document).filter(Boolean);
    if (docs.length) await this.set(docs.map(row).filter(Boolean), [], { seen: docs.at(-1).fields.at.timestampValue });
  }

  /** Reads single papers again, because something happened to them. What is true is what the database says, not who told. */
  async read(ids, pass) {
    const r = await this.ask(':batchGet', pass, { documents: ids.map((id) => `${this.root}/papers/${id}`) });
    const rows = r.map((x) => x.found && row(x.found)).filter(Boolean), gone = r.map((x) => x.missing?.split('/').pop()).filter(Boolean);
    for (const id of ids) this.told?.add(id);
    if (this.none.size > 2000) this.none.clear();
    for (const id of gone) this.none.set(id, Date.now());
    for (const p of rows) this.none.delete(p.id);
    await this.set(rows, gone.filter((id) => this.papers.has(id)));
  }

  /** Whose a paper is and whether it is out of sight. */
  async check(id, pass) {
    if (!this.papers.has(id) && !(Date.now() - this.none.get(id) < 30_000)) await this.read([id], pass);
    const p = this.papers.get(id);
    return p ? Response.json({ uid: p.uid, off: p.off }) : new Response(null, { status: 404 });
  }

  /** What a shared link may say of a paper to anyone: not who shared it. */
  about(id) {
    const p = this.papers.get(id);
    return p && !p.off ? Response.json({ subject: p.subject, type: p.type, year: p.year, unit: p.unit, sem: p.sem }) : new Response(null, { status: 404 });
  }

  /** Each student counts once for a paper and once for whoever shared it. Nobody counts for their own. */
  async opened(ids, who) {
    for (const id of ids) {
      const p = this.papers.get(id);
      if (!p || p.off || p.uid === who) continue;
      for (const of of [id, 'by:' + p.uid]) {
        const sign = [...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(of + ' ' + who)))].slice(0, 12).map((b) => b.toString(16).padStart(2, '0')).join('');
        if (this.sql.exec('INSERT OR IGNORE INTO opens VALUES (?) RETURNING k', of + ' ' + sign).toArray().length) this.sql.exec('INSERT INTO sums VALUES (?, 1) ON CONFLICT (k) DO UPDATE SET n = n + 1', of);
      }
    }
    return new Response('Thanks');
  }

  readers(who) {
    const n = (k) => this.sql.exec('SELECT n FROM sums WHERE k = ?', k).toArray()[0]?.n ?? 0;
    const papers = {};
    for (const p of this.papers.values()) if (p.uid === who) papers[p.id] = n(p.id);
    return Response.json({ students: n('by:' + who), papers: Object.fromEntries(Object.entries(papers).filter(([, n]) => n > 0)) });
  }

  async set(rows, gone, more) {
    const changed = rows.filter((p) => JSON.stringify(p) !== JSON.stringify(this.papers.get(p.id)));
    if (!changed.length && !gone.length && !more) return;
    for (const p of changed) this.papers.set(p.id, p);
    for (const id of gone) {
      this.papers.delete(id);
      this.sql?.exec('DELETE FROM opens WHERE k > ? AND k < ?', id + ' ', id + '!');
      this.sql?.exec('DELETE FROM sums WHERE k = ?', id);
    }
    if (changed.length || gone.length || !this.meta.tag) {
      // Never the same twice, whatever the clock does.
      this.meta.tag = crypto.randomUUID().slice(0, 13);
      this.body = null;
    }
    Object.assign(this.meta, more);
    for (let i = 0; i < changed.length; i += 128) await this.store.put(Object.fromEntries(changed.slice(i, i + 128).map((p) => ['p:' + p.id, p])));
    for (let i = 0; i < gone.length; i += 128) await this.store.delete(gone.slice(i, i + 128).map((id) => 'p:' + id));
    await this.store.put('meta', this.meta);
  }
}
