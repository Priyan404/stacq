import { initializeApp } from 'https://www.gstatic.com/firebasejs/12.8.0/firebase-app.js';
import { initializeAuth, browserSessionPersistence, browserPopupRedirectResolver, connectAuthEmulator, onAuthStateChanged, signInWithPopup, signInWithCredential, GoogleAuthProvider, signOut } from 'https://www.gstatic.com/firebasejs/12.8.0/firebase-auth.js';
import { getFirestore, connectFirestoreEmulator, collection, doc, getDoc, getDocs, query, where, orderBy, limit, writeBatch, serverTimestamp } from 'https://www.gstatic.com/firebasejs/12.8.0/firebase-firestore-lite.js';
import config from './config.js';

const LOCAL = location.hostname === 'localhost' && config.local;
const IDLE = 20 * 60_000; // Left alone this long, the site signs out.
const KEPT = -1000; // A paper that was checked and kept is not hidden by reports again.
const ROOM = 10e9; // What Backblaze gives for nothing.

const app = initializeApp({ apiKey: config.key, authDomain: config.project + '.firebaseapp.com', projectId: config.project });
// The sign-in lasts only as long as this tab.
const auth = initializeAuth(app, { persistence: browserSessionPersistence, popupRedirectResolver: browserPopupRedirectResolver });
const db = getFirestore(app);
if (LOCAL) { connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true }); connectFirestoreEmulator(db, '127.0.0.1', 8080); }

// ---- Making the page. All words go in as text, never as HTML ----
const $ = (id) => document.getElementById(id);
const el = (tag, set, ...inside) => {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(set ?? {})) if (v != null && v !== false) { if (k in e && k !== 'list' && !k.startsWith('aria')) e[k] = v; else e.setAttribute(k, v === true ? '' : v); }
  e.append(...inside.flat().filter((x) => x != null && x !== false));
  return e;
};
const ICONS = {
  home: 'M3.5 10.5 12 3.5l8.5 7v8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2zM9.5 20.5v-6h5v6', reports: 'M12 4 2.8 19.5h18.4zM12 10v4.5M12 17.2v.1', papers: 'M6 3.5h8l4.5 4.5v10.5a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-13a2 2 0 0 1 2-2zM8.5 12h6M8.5 16h6',
  feedback: 'M5.5 4.5h13a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H11l-4.5 4v-4h-1a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2z', students: 'M12 11.5a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 20.5c.6-4 3.7-6 8-6s7.4 2 8 6', subjects: 'M12 6.5C10 5 7 4.5 3.5 4.5v13.5c3.5 0 6.5.5 8.5 2 2-1.5 5-2 8.5-2V4.5C17 4.5 14 5 12 6.5zM12 6.5V20',
  log: 'M12 20.5a8.5 8.5 0 1 0 0-17 8.5 8.5 0 0 0 0 17zM12 7.5V12l3 2', close: 'M6 6l12 12M18 6 6 18', search: 'M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13zM15.5 15.5 20 20', again: 'M19.5 12a7.5 7.5 0 1 1-2.2-5.3L19.5 9M19.5 4.5V9H15', out: 'M14 4.5H6.5a2 2 0 0 0-2 2v11a2 2 0 0 0 2 2H14M10.5 12h9.5M16.5 8.5 20 12l-3.5 3.5',
};
const icon = (name) => { const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), p = document.createElementNS(s.namespaceURI, 'path'); s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('class', 'i'); s.setAttribute('aria-hidden', 'true'); p.setAttribute('d', ICONS[name]); s.append(p); return s; };
const button = (text, look, onclick, more) => el('button', { type: 'button', className: look, onclick, ...more }, text);
const round = (name, label, onclick, look = '') => el('button', { type: 'button', className: 'round ' + look, 'aria-label': label, title: label, onclick }, icon(name));
const nothing = (title, text) => el('div', { className: 'card none' }, el('b', {}, title), text);
const s = (n, one, many = one + 's') => `${n.toLocaleString('en-IN')} ${n === 1 ? one : many}`;
const size = (b) => b >= 1e9 ? (b / 1e9).toFixed(2) + ' GB' : b >= 1e6 ? (b / 1e6).toFixed(1) + ' MB' : Math.ceil(b / 1e3) + ' KB';
const ms = (t) => t?.toMillis?.() ?? 0;
const ago = (t) => { const m = (Date.now() - t) / 60000; return !t ? '' : m < 1 ? 'just now' : m < 60 ? `${m | 0} min ago` : m < 1440 ? `${m / 60 | 0} h ago` : m < 2880 ? 'yesterday' : m < 10080 ? `${m / 1440 | 0} days ago` : new Date(t).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }); };

let toastOff;
function toast(text) { const t = $('toast'); t.textContent = text; t.classList.add('on'); clearTimeout(toastOff); toastOff = setTimeout(() => t.classList.remove('on'), 3200); }

/** Asks before something that cannot be taken back. Answers null, or what was typed. */
function ask(title, text, yes, { typed, red = true } = {}) {
  return new Promise((done) => {
    const box = $('ask'), words = typed && el('textarea', { maxLength: 300, 'aria-label': typed, placeholder: typed });
    const form = el('form', { method: 'dialog', onsubmit: (e) => { e.preventDefault(); box.close('yes'); } }, el('h2', {}, title), el('p', {}, text), words,
      el('div', { className: 'acts' }, button('Cancel', 'soft', () => box.close('')), el('button', { className: 'solid' + (red ? ' red' : '') }, yes)));
    box.replaceChildren(form);
    box.returnValue = '';
    box.onclose = () => done(box.returnValue === 'yes' ? (words ? words.value.trim() : '') : null);
    box.onclick = (e) => { if (e.target === box) box.close(''); };
    box.showModal();
  });
}

// ---- What is known ----
let me = null, lists = null, data = null;
const short = (c) => c === lists.everyone ? 'All courses' : lists.courses.find((x) => x.name === c)?.short ?? c;
const label = (p) => [p.unit, [p.type, p.year || ''].join(' ').trim()].filter(Boolean).join(', ');
const hidden = (p) => p.hidden === true || (p.flags ?? 0) >= 3;
const byItself = (p) => p.hidden !== true && (p.flags ?? 0) >= 3;

async function load() {
  const all = async (name, ...how) => (await getDocs(how.length ? query(collection(db, name), ...how) : collection(db, name))).docs.map((d) => ({ ...d.data(), id: d.id }));
  const now = new Date(), month = `${now.getFullYear()}${String(now.getMonth() + 1).padStart(2, '0')}`;
  const [papers, reports, feedback, users, blocked, usage, listed, log] = await Promise.all([
    all('papers'), all('reports'), all('feedback'), all('users'), all('blocked'), all('usage', where('month', '==', month)), Promise.all(lists.courses.map((c) => getDoc(doc(db, 'subjects', c.name)))), all('log', orderBy('at', 'desc'), limit(300)),
  ]);
  papers.sort((a, b) => ms(b.at) - ms(a.at));
  feedback.sort((a, b) => ms(b.at) - ms(a.at));
  const own = {};
  listed.forEach((d, i) => { if (d.exists()) try { own[lists.courses[i].name] = JSON.parse(d.data().list); } catch { /* not a list */ } });
  data = { papers, reports, feedback, users, blocked, usage, own, log, at: Date.now() };
}

/** Reports by paper, the most reported first. */
function reported() {
  const by = new Map();
  for (const r of data.reports) by.set(r.paper, [...(by.get(r.paper) ?? []), r]);
  return [...by].map(([id, all]) => ({ id, all, paper: data.papers.find((p) => p.id === id) })).sort((a, b) => b.all.length - a.all.length);
}

/** Everyone who has a profile here or has shared something. */
function people() {
  const by = new Map(data.users.map((u) => [u.id, { id: u.id, name: u.name, course: u.course, year: u.year, files: 0, bytes: 0, last: 0, opens: 0 }]));
  for (const p of data.papers) {
    const u = by.get(p.uid) ?? { id: p.uid, files: 0, bytes: 0, last: 0, opens: 0 };
    u.name ??= p.by; u.files++; u.bytes += p.size; u.last = Math.max(u.last, ms(p.at)); by.set(p.uid, u);
  }
  for (const b of data.blocked) { const u = by.get(b.id) ?? { id: b.id, name: b.name, files: 0, bytes: 0, last: 0, opens: 0 }; u.blocked = b; by.set(b.id, u); }
  for (const x of data.usage) { const u = by.get(x.uid); if (u) u.opens = x.opens; }
  return [...by.values()].sort((a, b) => b.files - a.files || b.opens - a.opens || (a.name ?? '').localeCompare(b.name ?? ''));
}

// ---- Changing things. Every change leaves a line in the log ----
const line = (what, about) => ({ what, about: about.slice(0, 300), who: me.email, at: serverTimestamp() });
function write(b, id, what, about) { b.set(id ? doc(db, 'log', id) : doc(collection(db, 'log')), line(what, about)); data.log.unshift({ what, about, who: me.email, at: { toMillis: () => Date.now() } }); }
const named = (p) => `${p.subject}, ${label(p)}, ${short(p.course)}, by ${p.by}`;

/** Runs one change, says how it went, and draws the page again. */
let busy = false;
async function change(said, work) {
  if (busy) return false;
  busy = true;
  document.body.inert = true;
  let ok = false;
  try { await work(); toast(said); ok = true; } catch (e) { toast(reason(e)); } finally { busy = false; document.body.inert = false; draw(); }
  return ok;
}
const reason = (e) => e.code === 'permission-denied' ? 'Not allowed. Sign in again and try once more.' : e.code === 'unavailable' || e instanceof TypeError ? 'No connection. Nothing was changed.' : e.message ?? 'That did not work.';

const file = async (p, kind, how) => fetch(`${config.files}/${kind}/${p.uid}/${p.id}`, { ...how, headers: { Authorization: 'Bearer ' + await auth.currentUser.getIdToken() } });

/** Has the list that every phone reads look at these papers again. If that fails it does so by itself within half a day. */
const told = async (papers) => {
  for (let i = 0; i < papers.length; i += 50) try { await fetch(`${config.files}/list?ids=${papers.slice(i, i + 50).map((p) => p.id)}`, { method: 'POST', headers: { Authorization: 'Bearer ' + await auth.currentUser.getIdToken() } }); } catch { /* as said above */ }
};

async function remove(papers) {
  const many = papers.length > 1;
  if (await ask(many ? `Remove ${papers.length} files?` : `Remove ${papers[0].subject}?`, 'This deletes the file for everyone and cannot be undone. To only take it out of sight, hide it instead.', 'Remove') === null) return;
  let left = 0;
  const ok = await change(many ? `${papers.length} files removed` : 'Removed for everyone', async () => {
    // The database checks each removal against the log, and allows only so many checks at once.
    for (let i = 0; i < papers.length; i += 6) {
      const some = papers.slice(i, i + 6), b = writeBatch(db), ids = new Set(some.map((p) => p.id));
      for (const p of some) { b.set(doc(db, 'log', p.id), line('Removed', named(p))); b.delete(doc(db, 'papers', p.id)); b.delete(doc(db, 'questions', p.id)); }
      const about = data.reports.filter((r) => ids.has(r.paper));
      for (const r of about) b.delete(doc(db, 'reports', r.id));
      await b.commit();
      for (const p of some) data.log.unshift({ what: 'Removed', about: named(p), who: me.email, at: { toMillis: () => Date.now() } });
      data.papers = data.papers.filter((p) => !ids.has(p.id));
      data.reports = data.reports.filter((r) => !ids.has(r.paper));
      for (const id of ids) chosen.delete(id);
      // The listing is gone, so nobody can open it any more. A file left behind only takes room.
      for (const r of await Promise.allSettled(some.map((p) => file(p, 'f', { method: 'DELETE' })))) if (r.status === 'rejected' || !r.value.ok) left++;
    }
  });
  if (ok) { $('side').close(); if (left) toast(`Removed. ${s(left, 'file')} could not be cleared from storage.`); }
}

const setHidden = (papers, to) => change(papers.length > 1 ? `${papers.length} files ${to ? 'hidden' : 'shown again'}` : to ? 'Hidden from everyone' : 'Everyone can see it again', async () => {
  for (let i = 0; i < papers.length; i += 200) {
    const b = writeBatch(db), some = papers.slice(i, i + 200);
    for (const p of some) b.update(doc(db, 'papers', p.id), to ? { hidden: true } : { hidden: false, flags: KEPT });
    write(b, null, to ? 'Hidden' : 'Shown again', some.length > 1 ? `${some.length} files: ${some.map((p) => p.subject).join(', ')}` : named(some[0]));
    await b.commit();
    for (const p of some) Object.assign(p, to ? { hidden: true } : { hidden: false, flags: KEPT });
  }
  await told(papers);
  chosen.clear();
});

const keep = (p, all) => change('Kept. Its reports are cleared.', async () => {
  const b = writeBatch(db);
  if (p) b.update(doc(db, 'papers', p.id), { hidden: false, flags: KEPT });
  for (const r of all) b.delete(doc(db, 'reports', r.id));
  write(b, null, p ? 'Kept' : 'Cleared reports', p ? `${named(p)}, after ${s(all.length, 'report')}` : 'for a file that is already gone');
  await b.commit();
  if (p) { Object.assign(p, { hidden: false, flags: KEPT }); await told([p]); }
  const ids = new Set(all.map((r) => r.id));
  data.reports = data.reports.filter((r) => !ids.has(r.id));
});

// ---- Pages ----
const chosen = new Set();
const seen = { papers: { words: '', kind: '', course: '', sem: '', most: 100 }, students: { words: '', only: '', most: 100 }, feedback: { kind: '' }, subjects: { course: '', sem: 1, draft: null } };
const waiting = () => ({ reports: new Set(data.reports.map((r) => r.paper)).size, feedback: data.feedback.filter((f) => !f.done && f.kind !== 'rating').length });

const head = (title, ...more) => el('div', { className: 'head' }, el('h1', {}, title), el('div', { className: 'acts' }, ...more));
const search = (hint, state, then) => el('label', { className: 'find glass' }, icon('search'), el('input', { type: 'search', placeholder: hint, 'aria-label': hint, value: state.words, oninput: (e) => { state.words = e.target.value; state.most = 100; then(); } }));
const pick = (label, value, options, onpick) => el('select', { className: 'pick glass', 'aria-label': label, onchange: (e) => onpick(e.target.value) }, options.map(([v, t]) => el('option', { value: v, selected: String(v) === String(value) }, t)));
const segs = (options, value, onpick) => el('div', { className: 'segs glass', role: 'group' }, options.map(([v, t]) => button(t, '', () => onpick(v), { 'aria-pressed': String(v === value) })));
const match = (words, text) => { const t = text.toLowerCase(); return words.toLowerCase().split(/\s+/).every((w) => t.includes(w)); };

/** The first page of a file, fetched once it comes into view. */
const pictures = new Map();
const near = new IntersectionObserver((all) => { for (const x of all) if (x.isIntersecting) { near.unobserve(x.target); x.target.show(); } }, { rootMargin: '300px' });
function first(p) {
  const box = el('button', { type: 'button', className: 'first', 'aria-label': `Open ${p.subject}`, onclick: () => open(p) });
  box.show = async () => {
    try {
      if (!pictures.has(p.id)) { const r = await file(p, 't'); if (!r.ok) return; pictures.set(p.id, URL.createObjectURL(await r.blob())); }
      box.replaceChildren(el('img', { src: pictures.get(p.id), alt: '' }));
    } catch { /* The place for it stays empty. */ }
  };
  near.observe(box);
  return box;
}

const pages = {
  home() {
    const w = waiting(), notes = data.papers.filter((p) => p.note).length, used = data.papers.reduce((n, p) => n + p.size, 0), self = data.papers.filter(byItself).length;
    const opens = {};
    for (const u of data.usage) for (const [k, n] of Object.entries(u.subjects ?? {})) opens[k] = (opens[k] ?? 0) + n;
    const top = Object.entries(opens).sort((a, b) => b[1] - a[1]).slice(0, 6), sharers = people().filter((u) => u.files).slice(0, 6), week = data.papers.filter((p) => Date.now() - ms(p.at) < 7 * 864e5).length;
    const todo = [
      w.reports && ['reports', `${s(w.reports, 'file')} reported`, self ? `${s(self, 'file')} hidden until you decide` : 'Keep or remove', w.reports],
      w.feedback && ['feedback', s(w.feedback, 'problem or idea', 'problems and ideas'), 'Not done yet', w.feedback],
    ].filter(Boolean);
    return [
      head(todo.length ? 'Needs you' : 'All clear', round('again', 'Load again', again, 'glass')),
      el('div', { className: 'card' }, todo.length ? todo.map(([to, t, sub, n]) => el('a', { className: 'line', href: '#' + to }, icon(to), el('div', { className: 'grow' }, el('b', {}, t), el('small', {}, sub)), el('span', { className: 'tag' }, String(n)))) : el('div', { className: 'none' }, el('b', {}, 'Nothing is waiting'), 'No reports, no open problems.')),
      el('section', { className: 'part' }, el('h2', {}, 'Stacq now'), el('div', { className: 'figures' },
        [[data.papers.length - notes, 'question papers'], [notes, 'notes'], [data.users.length, data.users.length === 1 ? 'student' : 'students'], [data.usage.reduce((n, u) => n + u.opens, 0), 'opened this month']].map(([n, t]) => el('div', {}, el('strong', {}, n.toLocaleString('en-IN')), el('span', {}, t))))),
      el('div', { className: 'two' },
        el('section', { className: 'part' }, el('h2', {}, 'Most opened this month'), el('div', { className: 'card' }, top.length ? top.map(([k, n]) => el('div', { className: 'line' }, el('b', { className: 'grow' }, k), el('span', { className: 'n' }, String(n)))) : el('div', { className: 'none' }, 'Nothing was opened yet.'))),
        el('section', { className: 'part' }, el('h2', {}, 'Who shares most'), el('div', { className: 'card' }, sharers.length ? sharers.map((u) => el('div', { className: 'line' }, el('b', { className: 'grow' }, u.name), el('span', { className: 'n' }, String(u.files)))) : el('div', { className: 'none' }, 'Nobody has shared yet.')))),
      el('section', { className: 'part' }, el('h2', {}, 'Storage'), (() => { const i = el('i'); i.style.width = Math.min(100, used / ROOM * 100) + '%'; return el('div', { className: 'card note' }, el('b', {}, `${size(used)} of 10 GB free`), el('div', { className: 'fill' }, i), el('small', {}, `${s(week, 'file')} shared in the last 7 days`)); })()),
      el('button', { type: 'button', className: 'soft more phone', onclick: () => signOut(auth) }, 'Sign out'),
    ];
  },

  reports() {
    const all = reported();
    return [head('Reports'), !all.length ? nothing('No reports', 'When a student reports a file, it shows up here.') : el('div', { className: 'reports' }, all.map(({ paper: p, all: rs }) => {
      const why = {};
      for (const r of rs) why[r.reason] = (why[r.reason] ?? 0) + 1;
      const chips = el('div', { className: 'chips' }, Object.entries(why).sort((a, b) => b[1] - a[1]).map(([k, n]) => el('span', { className: 'chip' }, n > 1 ? `${k} ×${n}` : k)));
      if (!p) return el('article', { className: 'card note' }, el('h2', {}, 'Already taken down'), chips, el('div', { className: 'acts' }, button('Clear', 'soft', () => keep(null, rs))));
      return el('article', { className: 'card report' }, first(p), el('div', { className: 'about' },
        el('h2', {}, p.subject), el('p', {}, `${label(p)}, ${short(p.course)}, by ${p.by}`), chips,
        el('p', { className: 'muted' }, `${s(rs.length, 'student')} reported it, last ${ago(Math.max(...rs.map((r) => ms(r.at))))}. ${byItself(p) ? 'Hidden by itself.' : hidden(p) ? 'Hidden by you.' : 'Still visible.'}`),
        el('div', { className: 'acts', role: 'group', 'aria-label': 'Decide' }, button('Keep', 'solid', () => keep(p, rs)), button('Open', 'soft', () => open(p)), !hidden(p) && button('Hide', 'soft', () => setHidden([p], true)), button('Remove', 'soft red', () => remove([p])))));
    }))];
  },

  papers() {
    const q = seen.papers, list = el('div', { id: 'rows' });
    const sems = [...Array(8)].map((_, i) => [i + 1, `Sem ${i + 1}`]);
    const fill = () => {
      const now = data.papers.filter((p) => (!q.kind || (q.kind === 'note' ? p.note : q.kind === 'paper' ? !p.note : hidden(p))) && (!q.course || p.course === q.course) && (!q.sem || p.sem == q.sem) && match(q.words, `${p.subject} ${p.code} ${label(p)} ${p.by} ${p.course} ${short(p.course)}`));
      list.replaceChildren(now.length ? el('div', { className: 'card' }, now.slice(0, q.most).map((p) => el('div', { className: 'row' + (hidden(p) ? ' off' : ''), onclick: (e) => { if (e.target.type !== 'checkbox') open(p); } },
        el('input', { type: 'checkbox', checked: chosen.has(p.id), 'aria-label': `Choose ${p.subject} ${label(p)}`, onchange: (e) => { chosen[e.target.checked ? 'add' : 'delete'](p.id); bar(); } }),
        el('span', { className: 'name' }, el('button', { type: 'button', className: 'cut' }, el('b', {}, p.subject)), hidden(p) && el('span', { className: 'tag' }, 'Hidden')),
        el('span', {}, label(p)), el('span', {}, `${short(p.course)}, sem ${p.sem}`), el('span', { title: p.by }, p.by), el('span', { className: 'end' }, size(p.size))))) : nothing('Nothing found', 'Try other words or fewer filters.'),
      now.length > q.most ? button(`Show more of ${now.length}`, 'soft more', () => { q.most += 200; fill(); }) : '');
      all.textContent = now.length && now.every((p) => chosen.has(p.id)) ? 'Choose none' : `Choose all ${now.length || ''}`.trim();
      all.disabled = !now.length;
      all.onclick = () => { const none = now.every((p) => chosen.has(p.id)); for (const p of now) chosen[none ? 'delete' : 'add'](p.id); fill(); bar(); };
    };
    const all = button('', 'soft');
    const set = (k) => (v) => { q[k] = v; q.most = 100; fill(); };
    fill();
    return [head('Papers', all), el('div', { className: 'tools' }, search('Search subject, code, year or student', q, fill),
      pick('Kind', q.kind, [['', 'All'], ['paper', 'Papers'], ['note', 'Notes'], ['hidden', 'Hidden']], set('kind')),
      pick('Course', q.course, [['', 'Course'], [lists.everyone, 'All courses'], ...lists.courses.map((c) => [c.name, c.short])], set('course')),
      pick('Semester', q.sem, [['', 'Semester'], ...sems], set('sem'))), list];
  },

  feedback() {
    const q = seen.feedback, rated = data.feedback.filter((f) => f.stars > 0), mean = rated.reduce((n, f) => n + f.stars, 0) / (rated.length || 1);
    const now = data.feedback.filter((f) => !q.kind || (q.kind === 'open' ? !f.done && f.kind !== 'rating' : f.kind === q.kind));
    const who = new Map(people().map((u) => [u.id, u.name]));
    const done = (f, to) => change(to ? 'Marked as done' : 'Open again', async () => { const b = writeBatch(db); b.update(doc(db, 'feedback', f.id), { done: to }); await b.commit(); f.done = to; });
    const drop = async (f) => { if (await ask('Delete this?', f.text || `${f.stars} stars`, 'Delete') !== null) change('Deleted', async () => { const b = writeBatch(db); b.delete(doc(db, 'feedback', f.id)); write(b, null, 'Deleted feedback', f.text || `${f.stars} stars`); await b.commit(); data.feedback = data.feedback.filter((x) => x !== f); }); };
    return [head('Feedback', rated.length ? el('p', {}, `${mean.toFixed(1)} of 5 stars, from ${s(rated.length, 'rating')}`) : ''),
      el('div', { className: 'tools' }, segs([['', 'All'], ['open', 'Not done'], ['problem', 'Problems'], ['idea', 'Ideas'], ['rating', 'Ratings']], q.kind, (v) => { q.kind = v; draw(); })),
      now.length ? el('div', { className: 'card' }, now.map((f) => el('article', { className: 'note' + (f.done ? ' done' : '') },
        el('b', {}, f.kind === 'rating' ? `${f.stars} of 5 stars` : f.kind === 'idea' ? 'Idea' : 'Problem'), ' ', f.done && el('span', { className: 'tag' }, 'Done'),
        f.text && el('p', { className: 'said' }, el('span', {}, f.text)), el('p', {}, el('small', {}, `${who.get(f.uid) ?? 'A student'}, ${ago(ms(f.at))}, Stacq ${f.app}, ${f.phone}`)),
        el('div', { className: 'acts chips' }, f.kind !== 'rating' && button(f.done ? 'Open again' : 'Done', 'soft', () => done(f, !f.done)), button('Delete', 'soft red', () => drop(f)))))) : nothing('Nothing here', 'Problems, ideas and ratings from the app land here.')];
  },

  students() {
    const q = seen.students, list = el('div'), all = people();
    const block = async (u) => {
      const why = await ask(`Block ${u.name ?? 'this student'}?`, 'They can still read everything, but cannot share or change files. Files they shared stay.', 'Block', { typed: 'Why? Only you see this.' });
      if (why !== null) change('Blocked from sharing', async () => { const b = writeBatch(db), v = { name: (u.name || 'A student').slice(0, 100), why }; b.set(doc(db, 'blocked', u.id), { ...v, at: serverTimestamp() }); write(b, null, 'Blocked', `${v.name}${why ? ': ' + why : ''}`); await b.commit(); data.blocked.push({ id: u.id, ...v }); });
    };
    const free = (u) => change('Can share again', async () => { const b = writeBatch(db); b.delete(doc(db, 'blocked', u.id)); write(b, null, 'Unblocked', u.name ?? 'A student'); await b.commit(); data.blocked = data.blocked.filter((x) => x.id !== u.id); });
    const fill = () => {
      const now = all.filter((u) => (!q.only || (q.only === 'blocked' ? u.blocked : u.files)) && match(q.words, `${u.name ?? ''} ${u.course ?? ''} ${u.course ? short(u.course) : ''}`));
      list.replaceChildren(now.length ? el('div', { className: 'card' }, now.slice(0, q.most).map((u) => el('div', { className: 'line' },
        el('div', { className: 'grow' }, el('b', {}, u.name ?? 'No name yet'), el('small', {}, [u.course && `${short(u.course)}${u.year ? `, year ${u.year}` : ''}`, `${s(u.files, 'file')} shared`, u.opens ? `${u.opens} opened this month` : '', u.blocked?.why].filter(Boolean).join(', '))),
        u.files ? button('Files', 'soft wider', () => { Object.assign(seen.papers, { words: u.name, kind: '', course: '', sem: '' }); location.hash = 'papers'; }) : '',
        u.id === me.uid ? el('span', { className: 'chip' }, 'You') : u.blocked ? button('Unblock', 'solid', () => free(u)) : button('Block', 'soft red', () => block(u))))) : nothing('Nobody found', 'Try another name or course.'),
      now.length > q.most ? button(`Show more of ${now.length}`, 'soft more', () => { q.most += 200; fill(); }) : '');
    };
    fill();
    return [head('Students'), el('div', { className: 'tools' }, search('Search name or course', q, fill), pick('Who', q.only, [['', 'Everyone'], ['files', 'Shared something'], ['blocked', 'Blocked']], (v) => { q.only = v; fill(); })), list];
  },

  subjects() {
    const q = seen.subjects; q.course ||= lists.courses[0].name;
    const course = lists.courses.find((c) => c.name === q.course), own = data.own[q.course] ?? [], mine = own.some((x) => x[0] === q.sem), key = q.course + q.sem;
    const saved = (mine ? own : course.list).filter((x) => x[0] === q.sem).map((x) => [x[1], x[2]]);
    if (q.draft?.key !== key) q.draft = { key, rows: saved.map((x) => [...x]) };
    const rows = q.draft.rows, clean = () => rows.map(([c, n]) => [c.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 12), n.trim().replace(/\s+/g, ' ')]).filter(([, n]) => n);
    const keepBtn = button('Save', 'solid', () => store([...own.filter((x) => x[0] !== q.sem), ...clean().map(([c, n]) => [q.sem, c, n])], 'Subjects changed'));
    const check = () => { keepBtn.disabled = JSON.stringify(clean()) === JSON.stringify(saved) || !clean().length; };
    const store = (list, what) => change('Saved. Phones pick it up by themselves.', async () => { const b = writeBatch(db); list.sort((a, c) => a[0] - c[0]); b.set(doc(db, 'subjects', q.course), { list: JSON.stringify(list), at: serverTimestamp() }); write(b, null, what, `${course.short}, semester ${q.sem}`); await b.commit(); data.own[q.course] = list; q.draft = null; });
    const go = async (next) => { if (keepBtn.disabled || await ask('Leave without saving?', 'Your changes to this semester are lost.', 'Leave') !== null) { Object.assign(q, next, { draft: null }); } draw(); };
    check();
    return [head('Subjects'), el('div', { className: 'tools' }, pick('Course', q.course, lists.courses.map((c) => [c.name, c.short]), (v) => go({ course: v, sem: 1 })), segs([...Array(course.sems)].map((_, i) => [i + 1, `Sem ${i + 1}`]), q.sem, (v) => go({ sem: v }))),
      el('div', { className: 'card subjects' }, rows.length ? rows.map((r, i) => el('div', { className: 'subject' }, el('input', { className: 'cell', value: r[0], maxLength: 12, placeholder: 'Code', 'aria-label': 'Code', oninput: (e) => { r[0] = e.target.value; check(); } }), el('input', { className: 'cell', value: r[1], maxLength: 60, placeholder: 'Subject', 'aria-label': 'Subject', oninput: (e) => { r[1] = e.target.value; check(); } }), round('close', `Take out ${r[1] || 'this line'}`, () => { rows.splice(i, 1); draw(); }))) : el('div', { className: 'none' }, 'No subjects with a question paper here.')),
      el('div', { className: 'under' }, keepBtn, button('Add a subject', 'soft', () => { rows.push(['', '']); draw(); [...document.querySelectorAll('.subject')].at(-1)?.querySelector('input').focus(); }), mine && button('Use the built-in list again', 'soft', async () => { if (await ask('Use the built-in list?', 'Your own list for this semester is dropped.', 'Use it') !== null) store(own.filter((x) => x[0] !== q.sem), 'Subjects set back'); })),
      el('p', { className: 'part' }, mine ? 'You changed this semester. The app uses your list.' : 'This is the list built into the app, from the PTU curriculum.')];
  },

  log() {
    return [head('Log'), data.log.length ? el('div', { className: 'card' }, data.log.map((x) => el('div', { className: 'line' }, el('div', { className: 'grow' }, el('b', {}, x.what), el('small', { title: x.about }, x.about)), el('small', {}, ago(ms(x.at)))))) : nothing('Nothing yet', 'Everything you keep, hide, remove or block is written down here, and cannot be changed.')];
  },
};
const names = { home: 'Home', reports: 'Reports', papers: 'Papers', feedback: 'Feedback', students: 'Students', subjects: 'Subjects', log: 'Log' };

/** One file: what it looks like, its details, and what can be done. */
let shown;
async function open(p) {
  const side = $('side'), d = { ...p, unit: p.unit ?? '' }, kinds = () => d.note ? lists.notes : lists.papers, known = [...new Set([...lists.courses.flatMap((c) => c.list.map((x) => x[2])), ...data.papers.map((x) => x.subject)])].sort();
  const view = el('div', { className: 'first' }), save = button('Save', 'solid', null, { type: 'submit', onclick: null });
  const sel = (k, opts, read = String) => el('select', { value: d[k], onchange: (e) => { d[k] = read(e.target.value); if (k === 'note') { d.type = kinds()[0]; d.year = d.note ? 0 : new Date().getFullYear(); form(); } check(); } }, opts.map(([v, t]) => el('option', { value: v, selected: String(v) === String(d[k]) }, t)));
  const inp = (k, more, read = (v) => v) => el('input', { value: d[k], ...more, oninput: (e) => { d[k] = read(e.target.value); check(); } });
  const keys = ['note', 'subject', 'code', 'course', 'sem', 'type', 'year', 'unit'];
  const good = () => d.subject.trim() && (d.note || d.year >= 1990 && d.year <= 2100);
  const check = () => { save.disabled = !good() || keys.every((k) => d[k] === (p[k] ?? '')); };
  const fields = el('form', { className: 'form', onsubmit: (e) => { e.preventDefault(); change('Details corrected', async () => {
    const v = Object.fromEntries(keys.map((k) => [k, d[k]])); v.subject = v.subject.trim(); v.unit = d.note ? v.unit.trim().replace(/\s+/g, ' ') : ''; v.code = v.code.toUpperCase().replace(/[^A-Z0-9]/g, '');
    const b = writeBatch(db); b.update(doc(db, 'papers', p.id), v); write(b, null, 'Corrected', `${named(p)} to ${v.subject}, ${label(v)}, ${short(v.course)}`); await b.commit(); Object.assign(p, v); await told([p]);
  }).then((ok) => ok && side.close()); } });
  const form = () => fields.replaceChildren(
    el('label', { className: 'wide' }, 'Subject', inp('subject', { maxLength: 60, required: true, list: 'known' })), el('datalist', { id: 'known' }, known.map((value) => el('option', { value }))),
    el('label', {}, 'Code', inp('code', { maxLength: 12 })), el('label', {}, 'What it is', sel('note', [[false, 'Question paper'], [true, 'Notes']], (v) => v === 'true')),
    el('label', {}, 'Course', sel('course', [[lists.everyone, 'All courses'], ...lists.courses.map((c) => [c.name, c.short])])), el('label', {}, 'Semester', sel('sem', [...Array(8)].map((_, i) => [i + 1, i + 1]), Number)),
    el('label', {}, 'Type', sel('type', [...new Set([...kinds(), ...(d.note === p.note ? [p.type] : [])])].map((t) => [t, t]))), d.note ? el('label', {}, 'Unit or lesson', inp('unit', { maxLength: 60, placeholder: 'Unit 1, Matrices' })) : el('label', {}, 'Year', inp('year', { type: 'number', min: 1990, max: 2100 }, Number)),
    el('div', { className: 'acts wide' }, save, hidden(p) ? button('Show again', 'soft', () => setHidden([p], false).then((ok) => ok && side.close())) : button('Hide', 'soft', () => setHidden([p], true).then((ok) => ok && side.close())), button('Remove', 'soft red', () => remove([p]))));
  form(); check();
  side.replaceChildren(el('div', { className: 'pane' }, el('div', { className: 'head' }, el('div', { className: 'grow' }, el('h2', {}, p.subject), el('p', {}, el('small', {}, `By ${p.by}, ${ago(ms(p.at))}, ${size(p.size)}`))), round('close', 'Close', () => side.close(), 'glass')), view, fields));
  side.onclick = (e) => { if (e.target === side) side.close(); };
  side.onclose = () => { if (shown) URL.revokeObjectURL(shown); shown = null; side.replaceChildren(); };
  if (!side.open) side.showModal();
  try {
    const r = await file(p, 'f');
    if (!r.ok) throw Error(r.status === 404 ? 'The file is missing from storage.' : 'The file could not be opened.');
    const b = await r.blob();
    if (!view.isConnected) return;
    shown = URL.createObjectURL(new Blob([b], { type: 'application/pdf' }));
    // Phones do not show a PDF inside a page, so there it opens on its own.
    if (navigator.pdfViewerEnabled && matchMedia('(min-width: 861px)').matches) view.replaceWith(el('iframe', { src: shown + '#toolbar=0&view=FitH', title: `${p.subject}, all pages` }));
    else view.replaceWith(el('a', { className: 'solid line', href: shown, target: '_blank', rel: 'noopener' }, el('b', { className: 'grow' }, 'Open the file')));
  } catch (e) { view.replaceWith(el('div', { className: 'card none' }, e instanceof TypeError ? 'No connection to the file server.' : e.message)); }
}

/** What can be done with the files that are ticked. */
function bar() {
  const on = data && at() === 'papers' ? data.papers.filter((p) => chosen.has(p.id)) : [], box = $('bar');
  box.hidden = !on.length;
  if (on.length) box.replaceChildren(el('span', {}, `${on.length} chosen`), button('Hide', 'soft', () => setHidden(on, true)), on.some(hidden) ? button('Show', 'soft', () => setHidden(on, false)) : '', button('Remove', 'solid red', () => remove(on)));
}

const at = () => pages[location.hash.slice(1)] ? location.hash.slice(1) : 'home';
let was;
function draw() {
  if (!data) return;
  const now = at(), w = waiting(), main = $('page'), top = scrollY;
  $('nav').replaceChildren(el('div', { className: 'brand' }, el('img', { src: 'icon.svg', alt: '', width: 34, height: 34 }), 'Stacq admin'),
    ...Object.entries(names).map(([k, t]) => el('a', { href: '#' + k, 'aria-current': k === now ? 'page' : null }, icon(k), t, w[k] ? el('b', {}, String(w[k])) : '')), el('button', { type: 'button', className: 'out', onclick: () => signOut(auth) }, icon('out'), 'Sign out'));
  main.replaceChildren(...pages[now]().filter(Boolean));
  document.title = `${names[now]} | Stacq admin`;
  if (was !== now) { main.classList.remove('in'); void main.offsetWidth; main.classList.add('in'); scrollTo(0, 0); if (was) main.focus({ preventScroll: true }); was = now; } else scrollTo(0, top);
  bar();
}
addEventListener('hashchange', () => { if (at() !== 'subjects') seen.subjects.draft = null; draw(); });
const again = async () => { try { await load(); draw(); toast('Up to date'); } catch (e) { toast(reason(e)); } };

// ---- The way in and out ----
function shut(words, ready = true) {
  data = null; me = null; was = null; chosen.clear();
  for (const d of ['side', 'ask']) if ($(d).open) $(d).close();
  for (const u of pictures.values()) URL.revokeObjectURL(u);
  pictures.clear();
  $('page').replaceChildren(); $('nav').replaceChildren();
  $('site').hidden = true; $('bar').hidden = true; $('gate').hidden = false;
  $('gatesay').textContent = words; $('enter').hidden = !ready;
  document.title = 'Stacq admin';
}
let why = 'Only the person who runs Stacq can come in.';
$('enter').onclick = async () => {
  $('enter').disabled = true;
  try {
    if (LOCAL) await signInWithCredential(auth, GoogleAuthProvider.credential(JSON.stringify({ sub: 'boss', email: new URLSearchParams(location.search).get('as') ?? 'boss@ptuniv.edu.in', email_verified: true, name: 'Test Admin' })));
    else await signInWithPopup(auth, new GoogleAuthProvider().setCustomParameters({ hd: 'ptuniv.edu.in', prompt: 'select_account' }));
  } catch (e) {
    if (!['auth/popup-closed-by-user', 'auth/cancelled-popup-request'].includes(e.code)) $('gatesay').textContent = e.code === 'auth/popup-blocked' ? 'Your browser blocked the Google window. Allow pop-ups and try again.' : e.code === 'auth/unauthorized-domain' ? 'This address is not yet allowed in Firebase.' : 'That did not work. Check your internet and try again.';
  } finally { $('enter').disabled = false; }
};
onAuthStateChanged(auth, async (user) => {
  if (!user) { shut(why); why = 'Only the person who runs Stacq can come in.'; return; }
  shut('Checking your account.', false);
  try {
    lists ??= await (await fetch('lists.json')).json();
    me = user;
    // The same question the database asks itself before it gives anything away.
    const ok = (await getDoc(doc(db, 'admins', user.uid))).exists();
    if (!ok) throw Object.assign(Error(), { code: 'permission-denied' });
    await load();
    moved();
    $('gate').hidden = true; $('site').hidden = false;
    draw();
  } catch (e) {
    why = e.code === 'permission-denied' ? 'This account cannot open the admin site.' : 'Stacq could not be reached. Check your internet and try again.';
    await signOut(auth);
  }
});
let idle;
const moved = () => { clearTimeout(idle); if (data) idle = setTimeout(() => { why = 'Signed out, as nothing happened for 20 minutes.'; signOut(auth); }, IDLE); };
for (const e of ['pointerdown', 'keydown', 'scroll']) addEventListener(e, moved, { passive: true });
