import { createServer } from 'node:http';
import { readFileSync, writeFileSync, renameSync, statSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { airHandler } from './handler.mjs';

const directory = join(homedir(), '.config', 'sahaya');
const keyFile = join(directory, 'air-quality.key');
const key = readFileSync(keyFile, 'utf8').trim();
if (!key || (statSync(keyFile).mode & 0o077)) throw new Error('Use a private (0600) Air Quality key file');
const login = process.env.SAHAYA_TAILSCALE_LOGIN?.trim();
if (!login) throw new Error('Set SAHAYA_TAILSCALE_LOGIN to the allowed tailnet identity');
const ledger = join(directory, 'air-quality-requests.json');
function claim() {
  const now = Date.now();
  let timestamps = [];
  try { timestamps = JSON.parse(readFileSync(ledger, 'utf8')); }
  catch (error) { if (error.code !== 'ENOENT') throw error; }
  timestamps = timestamps.filter(time => Number.isSafeInteger(time) && time > now - 3_600_000);
  if (timestamps.length >= 50) return false;
  writeFileSync(`${ledger}.tmp`, JSON.stringify([...timestamps, now]), { mode: 0o600 });
  renameSync(`${ledger}.tmp`, ledger);
  return true;
}

// This loopback-only listener sits behind Tailscale Serve, which replaces client-supplied identity headers.
const handle = airHandler({key, area:true, claim, authorize: request => request.headers.get('tailscale-user-login') === login});
const server = createServer({ requestTimeout: 12_000, headersTimeout: 8_000, maxHeaderSize: 4096 }, async (req, res) => {
  try {
    if (!req.url?.startsWith('/air?') || req.method !== 'GET') {
      res.writeHead(404, { 'Cache-Control':'no-store' }).end();
      return;
    }
    const headers = new Headers();
    if (typeof req.headers['tailscale-user-login'] === 'string') headers.set('tailscale-user-login', req.headers['tailscale-user-login']);
    const response = await handle(new Request(`http://127.0.0.1${req.url}`, { headers }));
    res.writeHead(response.status, Object.fromEntries(response.headers)).end(await response.text());
  } catch { res.writeHead(500, { 'Cache-Control':'no-store' }).end(); }
});
server.listen(8787, '127.0.0.1', () => console.log('Air Quality listening on loopback:8787'));
