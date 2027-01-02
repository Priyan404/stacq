// The page behind a shared link, for anyone whose phone did not open it in Stacq. It names the paper and never holds it:
// the file itself is only given out after a college sign-in.
const safe = (s) => String(s).replace(/[&<>"']/g, (c) => '&#' + c.charCodeAt(0) + ';');
const MARK = '<svg class="mark" viewBox="0 0 60 60" aria-hidden="true"><rect x="6.5" y="32" width="37" height="15.5" rx="7.75" opacity=".72"/><rect class="top" x="16.5" y="12.5" width="37" height="15.5" rx="7.75"/></svg>';

const STYLE = `
@font-face{font-family:S;src:url(/schibsted.ttf);font-weight:400 900;font-display:swap}
:root{--bg:#f2f2f5;--card:#fff;--ink:#0c0c0f;--muted:#63636c;--line:#e4e4e9;--pen:#0c0c0f;--on:#fff;color-scheme:light dark}
@media(prefers-color-scheme:dark){:root{--bg:#000;--card:#19191c;--ink:#f5f5f7;--muted:#9c9ca5;--line:#2a2a2f;--pen:#f5f5f7;--on:#0c0c0f}}
*{box-sizing:border-box;margin:0}
body{min-height:100dvh;background:var(--bg);color:var(--ink);font:400 16px/1.45 S,system-ui,sans-serif;display:grid;place-items:center;padding:28px 16px}
main{width:100%;max-width:420px}
.mark{display:block;width:84px;height:84px;border-radius:25px;background:var(--pen);fill:var(--on);margin:0 auto 26px}
h1{font-size:30px;line-height:1.1;letter-spacing:-.03em;font-weight:700;text-align:center;text-wrap:balance}
.sub{color:var(--muted);text-align:center;margin:8px 0 28px;text-wrap:balance}
a.go{display:flex;align-items:center;justify-content:center;min-height:58px;border-radius:29px;font-weight:600;font-size:17px;text-decoration:none;background:var(--pen);color:var(--on)}
a.go+a.go{margin-top:10px;background:var(--card);color:var(--ink)}
a.go:active{transform:scale(.98)}
section{background:var(--card);border-radius:28px;padding:20px 20px 22px;margin-top:22px}
h2{font-size:17px;font-weight:700;letter-spacing:-.01em;margin-bottom:12px}
ol{list-style:none;padding:0;counter-reset:n;display:grid;gap:11px}
li{counter-increment:n;display:grid;grid-template-columns:26px 1fr;gap:12px}
li:before{content:counter(n);width:26px;height:26px;border-radius:13px;background:var(--pen);color:var(--on);font-weight:700;font-size:13px;display:grid;place-items:center}
@media(prefers-reduced-motion:no-preference){.top{animation:land 900ms 160ms cubic-bezier(.32,.72,0,1) both}@keyframes land{from{transform:translateY(-20px);opacity:0}}main>:not(.mark){animation:rise 620ms 120ms cubic-bezier(.32,.72,0,1) both}@keyframes rise{from{transform:translateY(18px);opacity:0}}}
`;

/** [about] is the paper, or null for one that is not there or for the page without a paper. [app] is what stacq.json says of the newest version. */
export function page(origin, id, about, app, agent = '') {
  const android = /Android/i.test(agent), apple = /iPhone|iPad|iPod/i.test(agent);
  const what = about && [about.unit, about.year ? `${about.type} ${about.year}` : about.type].filter(Boolean).join(', ');
  const title = about ? about.subject : id ? 'A paper on Stacq' : 'Stacq';
  const sub = about ? `${what}. Semester ${about.sem}.` : 'Question papers and study materials, shared by PTU students.';
  const open = id && `intent://p/${id}#Intent;scheme=stacq;package=com.stacq.ptu;S.browser_fallback_url=${encodeURIComponent(origin + '/Stacq.apk')};end`;
  const size = app?.size ? `, ${(app.size / 1e6).toFixed(0)} MB` : '';
  const get = `<a class="go" href="/Stacq.apk" download>${id ? 'Get' : 'Download'} Stacq for Android${size}</a>`;
  const body = android
    ? `${open ? `<a class="go" href="${safe(open)}">Open in Stacq</a>` : ''}${get}<section><h2>New here?</h2><ol><li>Download Stacq and open the file. If your phone asks, allow the installation.</li><li>Sign in with your college account, the one that ends in @ptuniv.edu.in.</li>${id ? '<li>Come back and tap the link again. It opens the paper straight away.</li>' : ''}</ol></section>`
    : `<section><h2>${apple ? 'Not on iPhone yet' : 'Open this on an Android phone'}</h2><p>${apple ? 'Stacq is an Android app for now. A version for iPhone comes later.' : 'Stacq is an Android app. Send this link to your phone and tap it there.'}</p></section>`;
  const html = `<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><title>${safe(title)}${title === 'Stacq' ? '' : ', Stacq'}</title><meta name="robots" content="noindex">
<meta property="og:site_name" content="Stacq"><meta property="og:type" content="website"><meta property="og:title" content="${safe(title)}"><meta property="og:description" content="${safe(about ? `${what}. Tap to open it in Stacq.` : sub)}"><meta property="og:url" content="${safe(origin + (id ? '/p/' + id : '/'))}"><meta property="og:image" content="${safe(origin)}/card.jpg"><meta property="og:image:width" content="1200"><meta property="og:image:height" content="630">
<meta name="theme-color" content="#f2f2f5" media="(prefers-color-scheme:light)"><meta name="theme-color" content="#000000" media="(prefers-color-scheme:dark)"><style>${STYLE}</style></head><body><main>${MARK}<h1>${safe(title)}</h1><p class="sub">${safe(sub)}</p>${body}</main></body></html>`;
  return new Response(html, { headers: { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'public, max-age=300', Vary: 'User-Agent', 'X-Content-Type-Options': 'nosniff', 'Referrer-Policy': 'no-referrer',
    'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; font-src 'self'; img-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'" } });
}

/** Proves to Android that links to this server may open in the app signed with this key. */
export const proof = () => Response.json([{
  relation: ['delegate_permission/common.handle_all_urls'],
  target: { namespace: 'android_app', package_name: 'com.stacq.ptu', sha256_cert_fingerprints: ['4C:F8:D5:85:65:07:71:0E:40:BF:00:F0:F6:F5:B0:8C:FF:5B:5D:27:58:A8:17:C5:29:58:4C:7C:9D:D9:1F:D2'] },
}], { headers: { 'Cache-Control': 'public, max-age=3600' } });
