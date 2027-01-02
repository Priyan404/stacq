import { after, before, beforeEach, test } from 'node:test';
import fs from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { Timestamp, collection, deleteDoc, doc, getDoc, getDocs, query, serverTimestamp, setDoc, updateDoc, where, writeBatch } from 'firebase/firestore';

let env;
const db = (uid, email = `${uid}@ptuniv.edu.in`, email_verified = true) =>
  env.authenticatedContext(uid, { email, email_verified }).firestore();
const me = { course: 'Computer Science', year: 1, second: false };

before(async () => {
  env = await initializeTestEnvironment({ projectId: 'demo-stacq', firestore: { rules: fs.readFileSync(process.env.RULES, 'utf8') } });
});
beforeEach(() => env.clearFirestore());
after(() => env.cleanup());

test('a verified student can keep their own profile', async () => {
  for (const mail of ['a@ptuniv.edu.in', 'A.B@PTUNIV.EDU.IN']) {
    const d = doc(db('a', mail), 'users/a');
    await assertSucceeds(getDoc(d));
    await assertSucceeds(setDoc(d, me));
    await assertSucceeds(setDoc(d, { ...me, year: 4, second: true }));
    await assertSucceeds(setDoc(d, { ...me, name: 'Asha R' }));
    await assertSucceeds(deleteDoc(d));
  }
});

test('outsiders and unverified mail are refused', async () => {
  const outsiders = [
    env.unauthenticatedContext().firestore(), env.authenticatedContext('a').firestore(),
    db('a', 'a@ptuniv.edu.in', false), db('a', 'a@gmail.com'), db('a', 'a@pec.edu'),
    db('a', 'a@ptuniv.edu.in.evil.com'), db('a', 'a@evil-ptuniv.edu.in'), db('a', 'a@ptunivxedu.in'),
    db('a', 'a@x@ptuniv.edu.in'),
  ];
  for (const d of outsiders) {
    await assertFails(getDoc(doc(d, 'users/a')));
    await assertFails(setDoc(doc(d, 'users/a'), me));
  }
});

test('nobody can touch or list other profiles', async () => {
  await env.withSecurityRulesDisabled((c) => setDoc(doc(c.firestore(), 'users/b'), me));
  const d = db('a');
  await assertFails(getDoc(doc(d, 'users/b')));
  await assertFails(setDoc(doc(d, 'users/b'), me));
  await assertFails(deleteDoc(doc(d, 'users/b')));
  await assertFails(getDocs(collection(d, 'users')));
});

test('malformed profiles are refused', async () => {
  const d = doc(db('a'), 'users/a');
  for (const bad of [{ ...me, admin: true }, { course: 'CSE', year: 1 }, { ...me, year: 0 }, { ...me, year: 5 }, { ...me, year: '1' },
    { ...me, year: 1.5 }, { ...me, course: '' }, { ...me, course: 'x'.repeat(61) }, { ...me, course: 7 }, { ...me, second: 'no' }, { ...me, name: 'A' }, { ...me, name: 'x'.repeat(41) }, { ...me, name: 7 }]) {
    await assertFails(setDoc(d, bad));
  }
});

test('every other collection is closed', async () => {
  const d = db('a');
  for (const path of ['files/x', 'users/a/private/x', 'papers/x/more/y', 'admins/b']) {
    await assertFails(getDoc(doc(d, path)));
    await assertFails(setDoc(doc(d, path), { a: 1 }));
  }
});

const ID = 'abcdefghij0123456789';
const paper = (extra = {}) => ({
  note: false, subject: 'Maths', code: '', course: 'Civil', sem: 3, type: 'End semester', year: 2025, size: 1000, uid: 'a', by: 'a', at: serverTimestamp(), ...extra,
});
const seed = (path, data) => env.withSecurityRulesDisabled((c) => setDoc(doc(c.firestore(), path), data));

test('students share under their own name; others can list it', async () => {
  await assertSucceeds(setDoc(doc(db('a'), 'papers/' + ID), paper()));
  await assertSucceeds(getDocs(query(collection(db('b'), 'papers'), where('sem', '==', 3), where('course', 'in', ['Civil', 'All']))));
  await assertFails(getDocs(collection(db('b', 'b@gmail.com'), 'papers')));
  await assertFails(getDocs(collection(db('b', 'b@ptuniv.edu.in', false), 'papers')));
  const google = env.authenticatedContext('a', { email: 'a@ptuniv.edu.in', email_verified: true, name: 'Asha R' }).firestore();
  await assertSucceeds(setDoc(doc(google, 'papers/z' + ID.slice(1)), paper({ by: 'Asha R' })));
});

test('forged or malformed listings are refused', async () => {
  const d = db('a');
  for (const bad of [{ uid: 'b' }, { by: 'Principal' }, { at: Timestamp.fromMillis(0) }, { sem: 9 }, { sem: '3' }, { size: 25000001 }, { size: 0 }, { year: 0 },
    { note: true }, { subject: '' }, { subject: 'x'.repeat(61) }, { extra: 1 }]) await assertFails(setDoc(doc(d, 'papers/' + ID), paper(bad)));
  await assertFails(setDoc(doc(d, 'papers/short'), paper()));
  await assertFails(setDoc(doc(db('a', 'a@ptuniv.edu.in', false), 'papers/' + ID), paper()));
});

test('the owner corrects details, and nothing else', async () => {
  const at = Timestamp.fromMillis(1e12);
  await seed('papers/' + ID, paper({ at }));
  const mine = doc(db('a'), 'papers/' + ID);
  await assertSucceeds(updateDoc(mine, { subject: 'Physics', code: 'PH1', course: 'All', sem: 1, type: 'CAT', year: 2024 }));
  await assertSucceeds(updateDoc(mine, { note: true, year: 0, type: 'Notes', unit: 'Unit 4, Complex functions' }));
  for (const bad of [{ uid: 'b' }, { size: 5 }, { at: serverTimestamp() }, { by: 'Principal' }, { year: 2025 }, { subject: '' }, { sem: 9 }, { unit: 4 }, { unit: 'x'.repeat(61) }, { extra: 1 }]) await assertFails(updateDoc(mine, bad));
  await assertFails(updateDoc(doc(db('b'), 'papers/' + ID), { subject: 'Other' }));
  await assertFails(updateDoc(doc(db('a', 'a@ptuniv.edu.in', false), 'papers/' + ID), { subject: 'Other' }));
  // A new name reaches older shares.
  const named = env.authenticatedContext('a', { email: 'a@ptuniv.edu.in', email_verified: true, name: 'Asha R' }).firestore();
  await assertSucceeds(updateDoc(doc(named, 'papers/' + ID), { by: 'Asha R' }));
});

test('only the owner removes a listing', async () => {
  await seed('papers/' + ID, paper());
  await assertFails(deleteDoc(doc(db('b'), 'papers/' + ID)));
  await assertSucceeds(deleteDoc(doc(db('a'), 'papers/' + ID)));
});

test('saved lists are private', async () => {
  const at = Timestamp.now();
  await assertSucceeds(setDoc(doc(db('b'), 'users/b/saved/' + ID), paper({ at, unit: 'Unit 1' })));
  await assertSucceeds(getDocs(collection(db('b'), 'users/b/saved')));
  await assertFails(getDocs(collection(db('a'), 'users/b/saved')));
  await assertFails(setDoc(doc(db('a'), 'users/b/saved/' + ID), paper({ at })));
});

test('students write reports for real papers and cannot read them', async () => {
  const r = { paper: ID, uid: 'b', reason: 'Unreadable', at: serverTimestamp() };
  await assertFails(setDoc(doc(db('b'), 'reports/' + ID + '_b'), r));
  await seed('papers/' + ID, paper());
  await assertSucceeds(setDoc(doc(db('b'), 'reports/' + ID + '_b'), r));
  await assertFails(setDoc(doc(db('a'), 'reports/' + ID + '_b'), r));
  await assertSucceeds(setDoc(doc(db('b'), 'reports/' + ID + '_b'), { ...r, reason: 'x'.repeat(300) }));
  await assertFails(setDoc(doc(db('b'), 'reports/' + ID + '_b'), { ...r, reason: 'x'.repeat(301) }));
  await assertFails(getDoc(doc(db('b'), 'reports/' + ID + '_b')));
});

test('feedback is seen only by its writer and whoever runs Stacq', async () => {
  const f = { uid: 'a', kind: 'problem', stars: 0, text: 'It stops', app: '3.1', phone: 'Pixel, Android 16', at: serverTimestamp() };
  const at = 'feedback/a_1767250000000';
  await assertSucceeds(setDoc(doc(db('a'), at), f));
  await assertSucceeds(setDoc(doc(db('a'), 'feedback/a_1767250000001'), { ...f, kind: 'rating', stars: 4, text: '' }));
  await assertFails(setDoc(doc(db('b'), 'feedback/a_1767250000002'), f));
  await assertFails(setDoc(doc(db('b'), 'feedback/a_1767250000002'), { ...f, uid: 'b' }));
  await assertFails(setDoc(doc(db('a'), 'feedback/a_1'), f));
  for (const bad of [{ kind: 'x' }, { stars: 6 }, { kind: 'rating' }, { text: '' }, { text: 'x'.repeat(1001) }, { phone: 7 }, { uid: 'b' }, { mail: 'a' }])
    await assertFails(setDoc(doc(db('a'), 'feedback/a_1767250000003'), { ...f, ...bad }));
  await assertFails(updateDoc(doc(db('a'), at), { text: 'Changed' }));
  await assertFails(getDoc(doc(db('b'), at)));
  await assertFails(deleteDoc(doc(db('b'), at)));
  await assertSucceeds(getDocs(query(collection(db('a'), 'feedback'), where('uid', '==', 'a'))));
  await seed('admins/b', { on: true });
  await assertFails(getDocs(collection(db('b'), 'feedback')));
  await assertSucceeds(getDocs(collection(google('b'), 'feedback')));
  await assertSucceeds(deleteDoc(doc(db('a'), at)));
});

test('questions come from whoever shared the paper', async () => {
  const q = (extra = {}) => ({ uid: 'a', q: '[]', at: serverTimestamp(), ...extra });
  await assertFails(setDoc(doc(db('a'), 'questions/' + ID), q()));
  await seed('papers/' + ID, paper());
  await assertSucceeds(setDoc(doc(db('a'), 'questions/' + ID), q()));
  await assertFails(setDoc(doc(db('b'), 'questions/' + ID), q({ uid: 'b' })));
  await assertFails(setDoc(doc(db('b'), 'questions/' + ID), q()));
  for (const bad of [{ q: 7 }, { q: 'x'.repeat(200001) }, { at: Timestamp.fromMillis(0) }, { extra: 1 }]) await assertFails(setDoc(doc(db('a'), 'questions/' + ID), q(bad)));
  await assertSucceeds(getDoc(doc(db('b'), 'questions/' + ID)));
  await assertFails(getDoc(doc(db('b', 'b@gmail.com'), 'questions/' + ID)));
  await assertFails(deleteDoc(doc(db('b'), 'questions/' + ID)));
  // The listing goes first when a paper is taken down.
  await assertSucceeds(deleteDoc(doc(db('a'), 'papers/' + ID)));
  await assertSucceeds(deleteDoc(doc(db('a'), 'questions/' + ID)));
});

test('nobody makes themselves the one who runs Stacq', async () => {
  await assertSucceeds(getDoc(doc(db('a'), 'admins/a')));
  await assertFails(setDoc(doc(db('a'), 'admins/a'), { on: true }));
  await assertFails(getDocs(collection(db('a'), 'admins')));
});

test('only whoever runs Stacq lists the subjects', async () => {
  const list = { list: '[[1,"MA1","Maths"]]', at: serverTimestamp() };
  await assertFails(setDoc(doc(db('a'), 'subjects/Civil'), list));
  await seed('admins/a', { on: true });
  await assertSucceeds(setDoc(doc(db('a'), 'subjects/Civil'), list));
  await assertFails(setDoc(doc(db('a', 'a@gmail.com'), 'subjects/Civil'), list));
  await assertFails(setDoc(doc(db('a'), 'subjects/Civil'), { ...list, extra: 1 }));
  await assertSucceeds(getDoc(doc(db('b'), 'subjects/Civil')));
  await assertFails(setDoc(doc(db('b'), 'subjects/Civil'), list));
});

test('a student asks once for a missing paper', async () => {
  const w = { course: 'Civil', key: 'MA1', subject: 'Maths', sem: 3, year: 2024, uid: 'a', at: serverTimestamp() };
  await assertSucceeds(setDoc(doc(db('a'), 'wants/a_3_2024_MA1'), w));
  await assertSucceeds(getDocs(query(collection(db('b'), 'wants'), where('course', '==', 'Civil'))));
  await assertSucceeds(setDoc(doc(db('a'), 'wants/a_3_0_MA1'), { ...w, year: 0 }));
  await assertFails(setDoc(doc(db('a'), 'wants/a_3_12_MA1'), { ...w, year: 12 }));
  await assertFails(setDoc(doc(db('a'), 'wants/a_3_2024_MA1x'), w));
  await assertFails(setDoc(doc(db('b'), 'wants/b_3_2024_MA1'), w));
  await assertFails(setDoc(doc(db('a'), 'wants/a_9_2024_MA1'), { ...w, sem: 9 }));
  await assertFails(deleteDoc(doc(db('b'), 'wants/a_3_2024_MA1')));
  await assertSucceeds(deleteDoc(doc(db('a'), 'wants/a_3_2024_MA1')));
});

test('usage is seen only by its owner and whoever runs Stacq', async () => {
  const u = { uid: 'a', course: 'Civil', month: '202612', opens: 3, subjects: { Maths: 3 }, at: serverTimestamp() };
  const month = (d) => getDocs(query(collection(d, 'usage'), where('month', '==', '202612')));
  await assertSucceeds(setDoc(doc(db('a'), 'usage/202612_a'), u));
  await assertFails(setDoc(doc(db('b'), 'usage/202612_a'), u));
  for (const bad of [{ opens: 0 }, { opens: '3' }, { month: 'x' }, { uid: 'b' }, { name: 'Asha' }]) await assertFails(setDoc(doc(db('a'), 'usage/202612_a'), { ...u, ...bad }));
  await assertFails(month(db('b')));
  await assertSucceeds(getDocs(query(collection(db('a'), 'usage'), where('uid', '==', 'a'))));
  await seed('admins/b', { on: true });
  await assertSucceeds(month(db('b')));
  await assertFails(deleteDoc(doc(db('b'), 'usage/202612_a')));
  await assertSucceeds(deleteDoc(doc(db('a'), 'usage/202612_a')));
});

const google = (uid, more = {}) => env.authenticatedContext(uid, { email: uid + '@ptuniv.edu.in', email_verified: true, auth_time: Math.floor(Date.now() / 1000) - 60, firebase: { sign_in_provider: 'google.com', identities: {} }, ...more }).firestore();
const report = (d, uid, extra = {}) => {
  const b = writeBatch(d);
  b.set(doc(d, 'reports/' + ID + '_' + uid), { paper: ID, uid, reason: 'Unreadable', at: serverTimestamp() });
  b.update(doc(d, 'papers/' + ID), { flags: 1, ...extra });
  return b.commit();
};

test('a report counts once, and only with the report itself', async () => {
  await seed('papers/' + ID, paper());
  await assertFails(updateDoc(doc(db('b'), 'papers/' + ID), { flags: 1 }));
  await assertFails(report(db('b'), 'b', { flags: 3 }));
  await assertFails(report(db('b'), 'b', { hidden: true }));
  await assertSucceeds(report(db('b'), 'b'));
  await assertFails(report(db('b'), 'b', { flags: 2 }));
  await assertSucceeds(report(db('c'), 'c', { flags: 2 }));
  // Its owner may still correct it, but not clear the count.
  await assertSucceeds(updateDoc(doc(db('a'), 'papers/' + ID), { subject: 'Physics' }));
  await assertFails(updateDoc(doc(db('a'), 'papers/' + ID), { flags: 0 }));
});

test('the admin site opens only for whoever runs Stacq, through Google, for 12 hours', async () => {
  await seed('papers/' + ID, paper());
  await seed('users/b', me);
  await seed('reports/' + ID + '_b', { paper: ID, uid: 'b', reason: 'x', at: Timestamp.now() });
  const all = (d) => ['users', 'reports', 'blocked', 'log'].map((c) => getDocs(collection(d, c)));
  for (const p of all(google('x'))) await assertFails(p);
  await seed('admins/x', { on: true });
  for (const p of all(google('x'))) await assertSucceeds(p);
  const old = Math.floor(Date.now() / 1000) - 50000;
  for (const d of [db('x'), google('x', { firebase: { sign_in_provider: 'password', identities: {} } }), google('x', { auth_time: old }), google('x', { email: 'x@gmail.com' }), google('x', { email_verified: false }), google('y')]) {
    for (const p of all(d)) await assertFails(p);
    await assertFails(updateDoc(doc(d, 'papers/' + ID), { hidden: true }));
    await assertFails(setDoc(doc(d, 'blocked/b'), { name: 'B', why: '', at: serverTimestamp() }));
  }
});

test('whoever runs Stacq corrects, hides and removes, and every removal is logged', async () => {
  await seed('admins/x', { on: true });
  await seed('papers/' + ID, paper({ flags: 3, at: Timestamp.fromMillis(1e12) }));
  await seed('questions/' + ID, { uid: 'a', q: '[]', at: Timestamp.now() });
  await seed('reports/' + ID + '_b', { paper: ID, uid: 'b', reason: 'x', at: Timestamp.now() });
  const d = google('x'), p = doc(d, 'papers/' + ID);
  await assertSucceeds(updateDoc(p, { subject: 'Physics', hidden: true, flags: -1000 }));
  for (const bad of [{ uid: 'x' }, { size: 5 }, { by: 'x' }, { at: serverTimestamp() }, { hidden: 'yes' }, { subject: '' }, { extra: 1 }]) await assertFails(updateDoc(p, bad));
  await assertFails(deleteDoc(p));
  const line = (extra = {}) => ({ what: 'Removed', about: 'Physics', who: 'x@ptuniv.edu.in', at: serverTimestamp(), ...extra });
  await assertFails(setDoc(doc(d, 'log/1'), line({ who: 'y@ptuniv.edu.in' })));
  const b = writeBatch(d);
  b.set(doc(d, 'log/' + ID), line());
  for (const path of ['papers/' + ID, 'questions/' + ID, 'reports/' + ID + '_b']) b.delete(doc(d, path));
  await assertSucceeds(b.commit());
  await assertFails(updateDoc(doc(d, 'log/' + ID), { about: 'Nothing' }));
  await assertFails(deleteDoc(doc(d, 'log/' + ID)));
});

test('a blocked student reads but does not share', async () => {
  await seed('admins/x', { on: true });
  await seed('papers/' + ID, paper());
  await assertSucceeds(setDoc(doc(google('x'), 'blocked/a'), { name: 'A', why: 'Spam', at: serverTimestamp() }));
  await assertFails(setDoc(doc(db('a'), 'papers/z' + ID.slice(1)), paper()));
  await assertFails(updateDoc(doc(db('a'), 'papers/' + ID), { subject: 'Other' }));
  await assertSucceeds(getDoc(doc(db('a'), 'papers/' + ID)));
  await assertSucceeds(getDoc(doc(db('a'), 'blocked/a')));
  await assertFails(deleteDoc(doc(db('a'), 'blocked/a')));
  await assertSucceeds(deleteDoc(doc(google('x'), 'blocked/a')));
  await assertSucceeds(setDoc(doc(db('a'), 'papers/z' + ID.slice(1)), paper()));
});

test('feedback is marked as done and not otherwise changed', async () => {
  await seed('admins/x', { on: true });
  await seed('feedback/a_1767250000000', { uid: 'a', kind: 'idea', stars: 0, text: 'More', app: '3.1', phone: 'P', at: Timestamp.now() });
  const f = (d) => doc(d, 'feedback/a_1767250000000');
  await assertSucceeds(updateDoc(f(google('x')), { done: true }));
  await assertFails(updateDoc(f(google('x')), { text: 'Less' }));
  await assertFails(updateDoc(f(db('a')), { done: false }));
});
