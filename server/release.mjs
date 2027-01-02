// Puts a built app where phones look for it: node release.mjs ../Stacq-3.5.apk 35 "What is new" "And this"
// Then deploy the worker. The app and what is said about it go out together.
import fs from 'node:fs';
import { createHash } from 'node:crypto';
const [apk, code, ...notes] = process.argv.slice(2);
const name = apk?.match(/Stacq-([\d.]+)\.apk$/)?.[1];
if (!name || !(Number(code) > 0) || !notes.length) throw new Error('node release.mjs ../Stacq-3.5.apk 35 "What is new"');
const file = fs.readFileSync(apk), to = new URL('./app/', import.meta.url);
fs.mkdirSync(to, { recursive: true });
fs.writeFileSync(new URL('Stacq.apk', to), file);
fs.writeFileSync(new URL('stacq.json', to), JSON.stringify({ code: Number(code), name, size: file.length, sha256: createHash('sha256').update(file).digest('hex'), notes }, null, 1) + '\n');
console.log(name, code, file.length);
