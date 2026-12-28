// invite: the page behind a shared friend link, https://<invite domain>/?u=<username>.
//
// Public (execute: any) and read-only: it echoes the username from the link and offers to open
// the app at openwatch://localhost/friend/<username>. It looks nothing up, so it reveals nothing
// about who uses OpenWatch.

const USERNAME = /^[a-z0-9][a-z0-9._]{1,18}[a-z0-9_]$/;

const page = (username) => `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Join me on OpenWatch</title>
<style>
:root{--bg:#f4f5f7;--card:#fff;--ink:#14161a;--muted:#5d6470;--accent:#1f6fd6}
@media (prefers-color-scheme:dark){:root{--bg:#0f0f0f;--card:#1b1b1b;--ink:#fff;--muted:#8c8c8c;--accent:#7db4f5}}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.45 system-ui,-apple-system,sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center;padding:16px;box-sizing:border-box}
.card{background:var(--card);border-radius:28px;padding:28px 24px;max-width:380px;width:100%;box-shadow:0 6px 24px rgba(0,0,0,.08);text-align:center}
.atom{width:72px;height:72px;border-radius:50%;background:#86b5fa;margin:0 auto 16px;box-shadow:inset -8px -10px 0 rgba(0,0,0,.08)}
h1{font-size:24px;margin:0 0 6px;font-weight:600;letter-spacing:-.3px}
p{margin:0 0 20px;color:var(--muted)}
.name{color:var(--ink);font-weight:600}
a.btn{display:block;background:var(--ink);color:var(--bg);text-decoration:none;border-radius:999px;padding:14px;font-weight:600;margin-bottom:10px}
small{color:var(--muted)}
</style></head><body><div class="card">
<div class="atom"></div>
${username
  ? `<h1>Join me on OpenWatch</h1><p>Add <span class="name">@${username}</span> to compete, cheer and keep each other going.</p>
<a class="btn" href="openwatch://localhost/friend/${username}">Open in OpenWatch</a>
<small>No app yet? Install OpenWatch, then search for @${username} in Friends.</small>`
  : `<h1>OpenWatch</h1><p>This invite link is missing a username.</p>`}
</div></body></html>`;

export default async ({ req, res }) => {
  const raw = String(req.query?.u ?? '').trim().replace(/^@+/, '').toLowerCase();
  const username = USERNAME.test(raw) && !raw.includes('..') ? raw : '';
  return res.text(page(username), 200, { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'public, max-age=300' });
};
