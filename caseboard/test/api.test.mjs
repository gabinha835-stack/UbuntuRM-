// Testes de API: permissões, pareamento, tempo real e arquivos.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import WebSocket from 'ws';

const port = 3999, base = `http://localhost:${port}`, dir = mkdtempSync(path.join(os.tmpdir(), 'cb-'));
let proc;
before(async () => {
  proc = spawn('node', ['server/index.js'], { env: { ...process.env, PORT: port, DATA_DIR: dir }, stdio: 'ignore' });
  for (let i = 0; i < 50; i++) { try { await fetch(base + '/api/info'); return; } catch { await new Promise((r) => setTimeout(r, 100)); } }
});
after(() => { proc.kill(); rmSync(dir, { recursive: true, force: true }); });

async function call(url, token, method = 'GET', body) {
  const form = body instanceof FormData;
  const res = await fetch(base + '/api' + url, { method, headers: { ...(token && { Authorization: 'Bearer ' + token }), ...(body && !form && { 'Content-Type': 'application/json' }) }, body: form ? body : body && JSON.stringify(body) });
  return { status: res.status, body: await res.json() };
}
const user = async (email) => (await call('/register', null, 'POST', { email, name: email, password: 'senha-forte' })).body.token;

test('fluxo completo', async () => {
  const ana = await user('ana@x.com'), bia = await user('bia@x.com');
  const cid = (await call('/cases', ana, 'POST', { name: 'Caso' })).body.id;
  assert.equal((await call('/cases/' + cid, bia)).status, 403, 'privado por padrão');

  const a = (await call(`/cases/${cid}/items`, ana, 'POST', { title: 'A' })).body.id;
  const b = (await call(`/cases/${cid}/items`, ana, 'POST', { title: 'B', status: 'fato' })).body.id;
  assert.equal((await call(`/cases/${cid}/links`, ana, 'POST', { a, b })).status, 200);
  let snap = (await call('/cases/' + cid, ana)).body;
  assert.equal(snap.links.length, 1);
  assert.equal(snap.items.find((i) => i.id === a).status, 'nao_verificado');

  await call(`/cases/${cid}/members`, ana, 'POST', { email: 'bia@x.com', role: 'viewer' });
  assert.equal((await call(`/cases/${cid}/items`, bia, 'POST', { title: 'C' })).status, 403);

  const { code, secret } = (await call('/pair', null, 'POST', {})).body;
  await call('/pair/approve', ana, 'POST', { code, caseId: cid, canMove: true });
  const tv = (await call('/pair/status', null, 'POST', { code, secret })).body.token;
  assert.equal((await call('/pair/status', null, 'POST', { code, secret })).status, 410, 'código de uso único');
  assert.equal((await call(`/cases/${cid}/items/${a}`, tv, 'PATCH', { x: 10 })).status, 200);
  assert.equal((await call(`/cases/${cid}/items/${a}`, tv, 'PATCH', { title: 'z' })).status, 403);
  assert.equal((await call('/cases', tv)).status, 403);

  const ws = new WebSocket(`ws://localhost:${port}/ws`);
  const messages = [];
  ws.on('message', (m) => messages.push(JSON.parse(m)));
  await new Promise((r) => ws.on('open', r));
  ws.send(JSON.stringify({ type: 'join', token: tv, caseId: cid }));
  await new Promise((r) => setTimeout(r, 200));
  await call(`/cases/${cid}/items`, ana, 'POST', { title: 'Ao vivo' });
  await new Promise((r) => setTimeout(r, 200));
  assert.equal(messages.filter((m) => m.type === 'changed').length, 2);

  const form = new FormData();
  form.append('file', new Blob(['<script>alert(1)</script>'], { type: 'text/html' }), 'relatório.html');
  const { fileId } = (await call(`/cases/${cid}/files`, ana, 'POST', form)).body;
  await call(`/cases/${cid}/items/${b}`, ana, 'PATCH', { fileId });
  const file = (await call('/cases/' + cid, ana)).body.items.find((i) => i.id === b).file;
  const dl = await fetch(base + file.url);
  assert.match(dl.headers.get('content-disposition'), /^attachment/);
  assert.equal((await fetch(`${base}/files/${fileId}`)).status, 403);

  snap = (await call('/cases/' + cid, ana)).body;
  const closed = new Promise((r) => ws.on('close', r));
  await call(`/cases/${cid}/devices/${snap.devices[0].id}`, ana, 'DELETE');
  assert.equal(await closed, 4003);
  assert.equal((await call('/cases/' + cid, tv)).status, 401);
});
