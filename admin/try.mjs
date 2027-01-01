// Shows the admin site on this computer, with the headers it has on the internet: node try.mjs
// It talks to the test servers only. Never to the real database.
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
const here = import.meta.dirname;
const headers = Object.fromEntries(JSON.parse(fs.readFileSync(path.join(here, 'vercel.json'))).headers[0].headers.map((h) => [h.key, h.value]));
headers['Content-Security-Policy'] = headers['Content-Security-Policy'].replace("connect-src 'self'", "connect-src 'self' http://127.0.0.1:9099 http://127.0.0.1:8080 http://127.0.0.1:8787");
const kinds = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml', '.ttf': 'font/ttf' };
http.createServer((q, r) => {
  const name = path.basename(new URL(q.url, 'http://x').pathname) || 'index.html';
  if (name === 'config.js') return r.writeHead(200, { ...headers, 'Content-Type': kinds['.js'] }).end("export default { key: 'x', project: 'stacq-00', files: 'http://127.0.0.1:8787', local: true };");
  const f = path.join(here, name);
  if (!kinds[path.extname(name)] || !fs.existsSync(f)) return r.writeHead(404, headers).end();
  r.writeHead(200, { ...headers, 'Content-Type': kinds[path.extname(name)] }).end(fs.readFileSync(f));
}).listen(5173, '127.0.0.1', () => console.log('http://localhost:5173'));
