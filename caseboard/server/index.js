// API REST + WebSocket do CaseBoard. Também serve o app compilado (dist/).
import express from 'express';
import multer from 'multer';
import { WebSocketServer } from 'ws';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { randomBytes, scryptSync, timingSafeEqual, createHash, createHmac, randomInt } from 'node:crypto';
import { rmSync } from 'node:fs';
import { get, all, run, SECRET, UPLOAD_DIR } from './db.js';

const app = express();
const server = http.createServer(app);
const PORT = Number(process.env.PORT || 3000);
const uid = (n = 12) => randomBytes(n).toString('base64url');
const sha = (s) => createHash('sha256').update(s).digest('hex'); // tokens só são guardados em hash
const fail = (status, message) => { throw Object.assign(new Error(message), { status }); };
const str = (v, max = 200) => String(v ?? '').trim().slice(0, max);

app.disable('x-powered-by');
if (process.env.TRUST_PROXY) app.set('trust proxy', 1);
app.use((req, res, next) => { res.set({ 'X-Content-Type-Options': 'nosniff', 'Referrer-Policy': 'no-referrer', 'X-Frame-Options': 'SAMEORIGIN' }); next(); });
app.use(express.json({ limit: '200kb' }));

// Limite simples por IP contra força bruta
const hits = new Map();
const limit = (name, max) => (req, res, next) => {
  const key = name + req.ip, now = Date.now();
  const h = hits.get(key)?.until > now ? hits.get(key) : { n: 0, until: now + 60_000 };
  hits.set(key, h);
  if (++h.n > max) return res.status(429).json({ error: 'Muitas tentativas. Aguarde um minuto.' });
  next();
};

/* ---------- autenticação e permissões ---------- */
// Um token representa um usuário (celular) ou um dispositivo pareado (TV).
function identify(token) {
  if (!token) return null;
  const h = sha(token);
  const s = get('SELECT u.id,u.name,u.email FROM sessions s JOIN users u ON u.id=s.user_id WHERE token=? AND expires>?', h, Date.now());
  if (s) return { user: s };
  const d = get('SELECT * FROM devices WHERE token=?', h);
  return d ? { device: d } : null;
}
function auth(req, res, next) {
  req.who = identify(req.get('authorization')?.replace('Bearer ', ''));
  req.who ? next() : res.status(401).json({ error: 'Sessão inválida ou expirada.' });
}
const userOnly = (req) => req.who.user || fail(403, 'Ação não permitida para este dispositivo.');
const RANK = { viewer: 1, editor: 2, owner: 3 };
const roleOf = (caseId, userId) => get('SELECT role FROM members WHERE case_id=? AND user_id=?', caseId, userId)?.role;
function access(who, caseId, min = 'viewer') {
  if (who.device) {
    // a TV perde o acesso se quem a pareou deixar de ser membro
    if (who.device.case_id === caseId && min === 'viewer' && roleOf(caseId, who.device.user_id)) return 'device';
    fail(403, 'Sem acesso a esta investigação.');
  }
  const role = roleOf(caseId, who.user.id);
  if (!role || RANK[role] < RANK[min]) fail(403, 'Sem permissão para esta investigação.');
  return role;
}

/* ---------- tempo real ---------- */
const wss = new WebSocketServer({ server, path: '/ws', maxPayload: 4096 });
const allowed = (ws) => { const who = identify(ws.token); try { who && access(who, ws.caseId); return !!who; } catch { return false; } };
function broadcast(caseId, msg) {
  for (const ws of wss.clients) {
    if (ws.caseId !== caseId || ws.readyState !== 1) continue;
    if (allowed(ws)) ws.send(JSON.stringify(msg)); else ws.close(4003, 'acesso revogado');
  }
}
wss.on('connection', (ws) => {
  ws.alive = true;
  ws.on('pong', () => (ws.alive = true));
  ws.on('message', (raw) => {
    let m; try { m = JSON.parse(raw); } catch { return; }
    if (m.type === 'join') {
      ws.token = str(m.token); ws.caseId = str(m.caseId);
      if (!allowed(ws)) return ws.close(4003, 'sem acesso');
      ws.send(JSON.stringify({ type: 'changed' }));
    } else if (m.type === 'tv' && ws.caseId && identify(ws.token)?.user && allowed(ws)) {
      // controle remoto: o celular troca a visão da TV ou foca um cartão
      broadcast(ws.caseId, { type: 'tv', view: str(m.view, 20), focus: str(m.focus, 40) });
    }
  });
});
setInterval(() => wss.clients.forEach((ws) => { if (!ws.alive) return ws.terminate(); ws.alive = false; ws.ping(); }), 30_000).unref();

const changed = (caseId, who, action) => {
  if (action) run('INSERT INTO history(case_id,who,action,at) VALUES(?,?,?,?)', caseId, who.user?.name ?? 'TV pareada', action, Date.now());
  broadcast(caseId, { type: 'changed' });
};

/* ---------- contas ---------- */
const hashPass = (p, salt = uid()) => `${salt}:${scryptSync(p, salt, 32).toString('hex')}`;
const checkPass = (p, stored) => timingSafeEqual(Buffer.from(hashPass(p, stored.split(':')[0])), Buffer.from(stored));
function newSession(user) {
  const token = uid(24);
  run('INSERT INTO sessions VALUES(?,?,?)', sha(token), user.id, Date.now() + 30 * 864e5);
  return { token, user: { id: user.id, name: user.name, email: user.email } };
}
app.post('/api/register', limit('reg', 20), (req, res) => {
  const email = str(req.body.email).toLowerCase(), name = str(req.body.name, 60), password = String(req.body.password ?? '');
  if (!/^\S+@\S+\.\S+$/.test(email) || !name || password.length < 8) fail(400, 'Informe nome, e-mail válido e senha com 8+ caracteres.');
  if (get('SELECT 1 FROM users WHERE email=?', email)) fail(409, 'E-mail já cadastrado.');
  const user = { id: uid(), email, name };
  run('INSERT INTO users VALUES(?,?,?,?)', user.id, email, name, hashPass(password));
  res.json(newSession(user));
});
app.post('/api/login', limit('login', 15), (req, res) => {
  const u = get('SELECT * FROM users WHERE email=?', str(req.body.email).toLowerCase());
  if (!u || !checkPass(String(req.body.password ?? ''), u.pass)) fail(401, 'E-mail ou senha incorretos.');
  res.json(newSession(u));
});
app.post('/api/logout', auth, (req, res) => { run('DELETE FROM sessions WHERE token=?', sha(req.get('authorization').slice(7))); res.json({}); });

/* ---------- investigações ---------- */
const DEFAULT_CATEGORIES = ['Testemunho', 'Documento', 'Objeto', 'Comunicação', 'Financeiro'];
app.get('/api/cases', auth, (req, res) => {
  const u = userOnly(req);
  res.json(all(`SELECT c.id,c.name,c.description,c.created,m.role,(SELECT COUNT(*) FROM items i WHERE i.case_id=c.id) count
    FROM cases c JOIN members m ON m.case_id=c.id WHERE m.user_id=? ORDER BY c.created DESC`, u.id));
});
app.post('/api/cases', auth, (req, res) => {
  const u = userOnly(req), name = str(req.body.name, 100) || fail(400, 'Dê um nome à investigação.'), id = uid();
  run('INSERT INTO cases VALUES(?,?,?,?,?)', id, name, str(req.body.description, 2000), JSON.stringify(DEFAULT_CATEGORIES), Date.now());
  run('INSERT INTO members VALUES(?,?,?)', id, u.id, 'owner');
  changed(id, req.who, `criou a investigação “${name}”`);
  res.json({ id });
});

const sign = (id, exp) => createHmac('sha256', SECRET).update(`${id}.${exp}`).digest('base64url');
const fileUrl = (id) => { const exp = (Math.floor(Date.now() / 36e5) + 12) * 36e5; return `/files/${id}?exp=${exp}&sig=${sign(id, exp)}`; };

app.get('/api/cases/:id', auth, (req, res) => {
  const id = req.params.id, role = access(req.who, id);
  const c = get('SELECT * FROM cases WHERE id=?', id);
  const items = all('SELECT * FROM items WHERE case_id=? ORDER BY created', id).map((r) => {
    const d = JSON.parse(r.data);
    const f = d.fileId && get('SELECT * FROM files WHERE id=? AND case_id=?', d.fileId, id);
    return { ...d, id: r.id, created: r.created, file: f ? { name: f.name, mime: f.mime, url: fileUrl(f.id) } : null };
  });
  res.json({
    ...c, categories: JSON.parse(c.categories), role,
    canMove: req.who.device ? !!req.who.device.can_move && RANK[roleOf(id, req.who.device.user_id)] >= 2 : RANK[role] >= 2,
    items,
    links: all('SELECT * FROM links WHERE case_id=?', id).map((l) => ({ ...JSON.parse(l.data), id: l.id, a: l.a, b: l.b })),
    history: req.who.user ? all('SELECT who,action,at FROM history WHERE case_id=? ORDER BY id DESC LIMIT 200', id) : [],
    members: req.who.user ? all('SELECT u.id,u.name,u.email,m.role FROM members m JOIN users u ON u.id=m.user_id WHERE case_id=?', id) : [],
    devices: req.who.user ? all('SELECT id,can_move,created FROM devices WHERE case_id=?', id) : [],
  });
});
app.patch('/api/cases/:id', auth, (req, res) => {
  const id = req.params.id; userOnly(req); access(req.who, id, 'editor');
  const { name, description, categories } = req.body;
  if (str(name)) run('UPDATE cases SET name=? WHERE id=?', str(name, 100), id);
  if (description !== undefined) run('UPDATE cases SET description=? WHERE id=?', str(description, 2000), id);
  if (Array.isArray(categories)) run('UPDATE cases SET categories=? WHERE id=?', JSON.stringify([...new Set(categories.map((x) => str(x, 40)).filter(Boolean))].slice(0, 40)), id);
  changed(id, req.who, 'atualizou os dados da investigação');
  res.json({});
});
app.delete('/api/cases/:id', auth, (req, res) => {
  const id = req.params.id; userOnly(req); access(req.who, id, 'owner');
  const files = all('SELECT id FROM files WHERE case_id=?', id);
  run('DELETE FROM cases WHERE id=?', id);
  files.forEach((f) => rmSync(path.join(UPLOAD_DIR, f.id), { force: true }));
  broadcast(id, { type: 'changed' });
  res.json({});
});

/* ---------- cartões ---------- */
const TYPES = ['nota', 'imagem', 'documento', 'pessoa', 'organizacao', 'local', 'grupo'];
const STATUS = ['fato', 'hipotese', 'nao_verificado'];
// Lista branca de campos; qualquer outra coisa enviada é ignorada.
function cleanItem(b, caseId) {
  const d = {}, has = (k) => b[k] !== undefined;
  if (has('type')) d.type = TYPES.includes(b.type) ? b.type : fail(400, 'Tipo inválido.');
  if (has('status')) d.status = STATUS.includes(b.status) ? b.status : fail(400, 'Classificação inválida.');
  for (const [k, max] of [['title', 140], ['text', 5000], ['category', 40], ['date', 25], ['source', 300]]) if (has(k)) d[k] = str(b[k], max);
  if (has('alert')) d.alert = !!b.alert;
  for (const k of ['x', 'y']) if (has(k)) d[k] = Math.max(-20000, Math.min(20000, Number(b[k]) || 0));
  for (const [k, max] of [['lat', 90], ['lng', 180]]) if (has(k)) {
    const n = b[k] === null || b[k] === '' ? null : Number(b[k]);
    if (n !== null && !(Math.abs(n) <= max)) fail(400, 'Coordenada inválida.');
    d[k] = n;
  }
  if (has('groupId')) d.groupId = str(b.groupId, 40);
  if (has('fileId')) {
    d.fileId = str(b.fileId, 40);
    if (d.fileId && !get('SELECT 1 FROM files WHERE id=? AND case_id=?', d.fileId, caseId)) fail(400, 'Arquivo inválido.');
  }
  return d;
}
const itemRow = (caseId, id) => get('SELECT * FROM items WHERE id=? AND case_id=?', id, caseId) || fail(404, 'Cartão não encontrado.');

app.post('/api/cases/:id/items', auth, (req, res) => {
  const cid = req.params.id; userOnly(req); access(req.who, cid, 'editor');
  const n = get('SELECT COUNT(*) n FROM items WHERE case_id=?', cid).n;
  const d = { type: 'nota', status: 'nao_verificado', title: '', x: (n % 4) * 390, y: Math.floor(n / 4) * 380, ...cleanItem(req.body, cid) };
  if (!d.title) fail(400, 'Informe um título.');
  const id = uid();
  run('INSERT INTO items VALUES(?,?,?,?)', id, cid, JSON.stringify(d), Date.now());
  changed(cid, req.who, `adicionou “${d.title}”`);
  res.json({ id });
});
app.patch('/api/cases/:id/items/:item', auth, (req, res) => {
  const cid = req.params.id, old = JSON.parse(itemRow(cid, req.params.item).data);
  const patch = cleanItem(req.body, cid);
  const onlyMove = Object.keys(patch).every((k) => k === 'x' || k === 'y');
  const dev = req.who.device;
  if (dev) {
    if (!(onlyMove && dev.case_id === cid && dev.can_move && RANK[roleOf(cid, dev.user_id)] >= 2)) fail(403, 'Esta TV não pode editar.');
  } else access(req.who, cid, 'editor');
  if (patch.title === '') fail(400, 'Informe um título.');
  const d = { ...old, ...patch };
  run('UPDATE items SET data=? WHERE id=?', JSON.stringify(d), req.params.item);
  if (old.fileId && old.fileId !== d.fileId) { // remove o anexo substituído
    run('DELETE FROM files WHERE id=?', old.fileId); rmSync(path.join(UPLOAD_DIR, old.fileId), { force: true });
  }
  const labels = { title: 'título', text: 'texto', status: 'classificação', category: 'categoria', date: 'data', alert: 'alerta', groupId: 'grupo', fileId: 'arquivo', lat: 'latitude', lng: 'longitude', source: 'fonte', type: 'tipo' };
  const fields = Object.keys(patch).filter((k) => labels[k] && patch[k] !== old[k]).map((k) => labels[k]);
  const status = patch.status && patch.status !== old.status ? ` (${old.status} → ${patch.status})` : '';
  changed(cid, req.who, fields.length ? `editou “${d.title}”: ${fields.join(', ')}${status}` : null);
  res.json({});
});
app.delete('/api/cases/:id/items/:item', auth, (req, res) => {
  const cid = req.params.id; userOnly(req); access(req.who, cid, 'editor');
  const d = JSON.parse(itemRow(cid, req.params.item).data);
  run('DELETE FROM items WHERE id=?', req.params.item);
  if (d.fileId) { run('DELETE FROM files WHERE id=?', d.fileId); rmSync(path.join(UPLOAD_DIR, d.fileId), { force: true }); }
  changed(cid, req.who, `excluiu “${d.title}”`);
  res.json({});
});

/* ---------- conexões (sempre manuais) ---------- */
app.post('/api/cases/:id/links', auth, (req, res) => {
  const cid = req.params.id; userOnly(req); access(req.who, cid, 'editor');
  const { a, b } = req.body;
  if (a === b) fail(400, 'Escolha dois cartões diferentes.');
  const [ta, tb] = [a, b].map((i) => JSON.parse(itemRow(cid, str(i, 40)).data).title);
  const data = { label: str(req.body.label, 80), status: STATUS.includes(req.body.status) ? req.body.status : 'nao_verificado', arrow: !!req.body.arrow };
  run('INSERT INTO links VALUES(?,?,?,?,?)', uid(), cid, a, b, JSON.stringify(data));
  changed(cid, req.who, `conectou “${ta}” a “${tb}”`);
  res.json({});
});
app.delete('/api/cases/:id/links/:link', auth, (req, res) => {
  const cid = req.params.id; userOnly(req); access(req.who, cid, 'editor');
  if (!run('DELETE FROM links WHERE id=? AND case_id=?', req.params.link, cid).changes) fail(404, 'Conexão não encontrada.');
  changed(cid, req.who, 'removeu uma conexão');
  res.json({});
});

/* ---------- arquivos protegidos ---------- */
const upload = multer({ storage: multer.diskStorage({ destination: UPLOAD_DIR, filename: (r, f, cb) => cb(null, uid()) }), limits: { fileSize: 20 * 1024 * 1024, files: 1 } });
app.post('/api/cases/:id/files', auth, (req, res, next) => { userOnly(req); access(req.who, req.params.id, 'editor'); next(); }, upload.single('file'), (req, res) => {
  const f = req.file || fail(400, 'Nenhum arquivo enviado.');
  const name = Buffer.from(f.originalname, 'latin1').toString('utf8').slice(0, 200);
  run('INSERT INTO files VALUES(?,?,?,?)', f.filename, req.params.id, name, f.mimetype);
  res.json({ fileId: f.filename });
});
const INLINE = ['image/jpeg', 'image/png', 'image/webp', 'image/gif', 'application/pdf'];
app.get('/files/:id', (req, res) => {
  const { id } = req.params, exp = Number(req.query.exp), sig = Buffer.from(String(req.query.sig));
  const good = Buffer.from(sign(id, exp));
  if (!(exp > Date.now()) || sig.length !== good.length || !timingSafeEqual(sig, good)) fail(403, 'Link expirado ou inválido.');
  const f = get('SELECT * FROM files WHERE id=?', id) || fail(404, 'Arquivo não encontrado.');
  const inline = INLINE.includes(f.mime); // HTML, SVG etc. sempre viram download
  res.set({ 'Content-Type': inline ? f.mime : 'application/octet-stream', 'Content-Disposition': `${inline ? 'inline' : 'attachment'}; filename*=UTF-8''${encodeURIComponent(f.name)}`, 'Cache-Control': 'private, max-age=3600' });
  res.sendFile(path.join(UPLOAD_DIR, f.id), { dotfiles: 'allow' });
});

/* ---------- compartilhamento ---------- */
app.post('/api/cases/:id/members', auth, (req, res) => {
  const cid = req.params.id; userOnly(req); access(req.who, cid, 'owner');
  const u = get('SELECT * FROM users WHERE email=?', str(req.body.email).toLowerCase()) || fail(404, 'Essa pessoa precisa criar uma conta primeiro.');
  if (roleOf(cid, u.id) === 'owner') fail(400, 'O dono não pode ser alterado.');
  const role = req.body.role;
  if (role === 'remove') {
    run('DELETE FROM members WHERE case_id=? AND user_id=?', cid, u.id);
    run('DELETE FROM devices WHERE case_id=? AND user_id=?', cid, u.id);
  } else if (role === 'viewer' || role === 'editor') run('INSERT INTO members VALUES(?,?,?) ON CONFLICT DO UPDATE SET role=excluded.role', cid, u.id, role);
  else fail(400, 'Permissão inválida.');
  changed(cid, req.who, role === 'remove' ? `removeu o acesso de ${u.name}` : `deu a ${u.name} a permissão ${role === 'editor' ? 'editar' : 'visualizar'}`);
  res.json({});
});

/* ---------- pareamento TV ---------- */
const pairs = new Map(); // código -> { secret, expires, token }
const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
app.post('/api/pair', limit('pair', 20), (req, res) => {
  for (const [k, v] of pairs) if (v.expires < Date.now()) pairs.delete(k);
  if (pairs.size > 1000) fail(503, 'Servidor ocupado.');
  const code = Array.from({ length: 6 }, () => ALPHABET[randomInt(ALPHABET.length)]).join('');
  const secret = uid(24);
  pairs.set(code, { secret, expires: Date.now() + 10 * 60_000 });
  res.json({ code, secret });
});
app.post('/api/pair/status', (req, res) => {
  const p = pairs.get(str(req.body.code));
  if (!p || p.expires < Date.now() || p.secret !== req.body.secret) fail(410, 'Código expirado.');
  if (!p.token) return res.json({});
  pairs.delete(str(req.body.code)); // uso único
  res.json({ token: p.token, caseId: p.caseId });
});
app.post('/api/pair/approve', auth, limit('approve', 10), (req, res) => {
  const u = userOnly(req), p = pairs.get(str(req.body.code).toUpperCase()), cid = str(req.body.caseId);
  if (!p || p.expires < Date.now() || p.token) fail(404, 'Código inválido ou expirado. Confira a TV.');
  access(req.who, cid);
  p.token = uid(24); p.caseId = cid;
  run('INSERT INTO devices VALUES(?,?,?,?,?,?)', sha(p.token), uid(6), cid, u.id, req.body.canMove ? 1 : 0, Date.now());
  changed(cid, req.who, 'conectou uma TV');
  res.json({});
});
app.delete('/api/cases/:id/devices/:dev', auth, (req, res) => {
  const cid = req.params.id; userOnly(req); access(req.who, cid, 'editor');
  run('DELETE FROM devices WHERE id=? AND case_id=?', req.params.dev, cid);
  changed(cid, req.who, 'desconectou uma TV');
  res.json({});
});

// Endereço na rede local, para o QR Code funcionar quando a TV abre "localhost"
app.get('/api/info', (req, res) => {
  const ip = Object.values(os.networkInterfaces()).flat().find((i) => i.family === 'IPv4' && !i.internal)?.address;
  res.json({ publicUrl: process.env.PUBLIC_URL || null, lanUrl: ip ? `http://${ip}:${PORT}` : null });
});

const dist = path.resolve(import.meta.dirname, '../dist');
app.use(express.static(dist));
app.get(/^\/(?!api|files).*/, (req, res) => res.sendFile(path.join(dist, 'index.html')));
app.use('/api', (req, res) => res.status(404).json({ error: 'Rota não encontrada.' }));
app.use((err, req, res, next) => {
  const status = err.status || (err.code === 'LIMIT_FILE_SIZE' ? 413 : 500);
  if (status === 500) console.error(err);
  res.status(status).json({ error: status === 413 ? 'Arquivo grande demais (máx. 20 MB).' : status === 500 ? 'Erro interno.' : err.message });
});
server.listen(PORT, () => console.log(`CaseBoard em http://localhost:${PORT}  (TV: /tv)`));
