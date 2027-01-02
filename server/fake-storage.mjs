// A stand-in for the Backblaze bucket, for tests on this computer only.
import http from 'node:http';
const files = new Map();
let slow = !!process.env.SLOW;
http.createServer((q, r) => {
  if (q.url === "/slow") return slow = !slow, r.end(String(slow));
  if (q.headers.range || q.method === "GET") console.log(q.method, q.url.slice(-28), q.headers.range ?? "all");
  if (!/^AWS4-HMAC-SHA256 Credential=/.test(q.headers.authorization ?? '')) return r.writeHead(403).end();
  if (q.method === 'PUT') {
    const parts = [];
    q.on('data', (d) => parts.push(d)).on('end', () => { files.set(q.url, Buffer.concat(parts)); r.writeHead(200).end(); });
  } else if (!files.has(q.url)) r.writeHead(404).end();
  else if (q.method === 'DELETE') { files.delete(q.url); r.writeHead(204).end(); }
  else {
    const all = files.get(q.url), part = q.headers.range?.match(/^bytes=(\d+)-(\d*)$/), from = part ? +part[1] : 0, to = part && part[2] ? Math.min(+part[2], all.length - 1) : all.length - 1, f = all.subarray(from, to + 1);
    // SLOW=1, or asking for /slow, makes it behave like the real one: far away, and about 1.5 MB a second.
    setTimeout(async () => {
      r.writeHead(part ? 206 : 200, { 'Content-Length': f.length, ...(part && { 'Content-Range': `bytes ${from}-${to}/${all.length}` }) });
      if (!slow || q.method === 'HEAD') return r.end(q.method === 'HEAD' ? undefined : f);
      for (let i = 0; i < f.length && !r.destroyed; i += 75000) { r.write(f.subarray(i, i + 75000)); await new Promise((ok) => setTimeout(ok, 50)); }
      r.end();
    }, slow ? 800 : 0);
  }
}).listen(9900, '127.0.0.1');
