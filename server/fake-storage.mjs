// A stand-in for the Backblaze bucket, for tests on this computer only.
import http from 'node:http';
const files = new Map();
http.createServer((q, r) => {
  if (!/^AWS4-HMAC-SHA256 Credential=/.test(q.headers.authorization ?? '')) return r.writeHead(403).end();
  if (q.method === 'PUT') {
    const parts = [];
    q.on('data', (d) => parts.push(d)).on('end', () => { files.set(q.url, Buffer.concat(parts)); r.writeHead(200).end(); });
  } else if (!files.has(q.url)) r.writeHead(404).end();
  else if (q.method === 'DELETE') { files.delete(q.url); r.writeHead(204).end(); }
  else { const f = files.get(q.url); r.writeHead(200, { 'Content-Length': f.length }); r.end(q.method === 'HEAD' ? undefined : f); }
}).listen(9900, '127.0.0.1');
