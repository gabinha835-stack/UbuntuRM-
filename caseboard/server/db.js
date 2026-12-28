// Banco SQLite (nativo do Node 22). Todo o estado persistente fica em DATA_DIR.
import { DatabaseSync } from 'node:sqlite';
import { mkdirSync, readFileSync, writeFileSync, existsSync } from 'node:fs';
import { randomBytes } from 'node:crypto';
import path from 'node:path';

export const DATA_DIR = process.env.DATA_DIR || path.resolve('data');
export const UPLOAD_DIR = path.join(DATA_DIR, 'uploads');
mkdirSync(UPLOAD_DIR, { recursive: true });

// Segredo que assina os links de arquivos (gerado na primeira execução).
const secretFile = path.join(DATA_DIR, 'secret');
if (!existsSync(secretFile)) writeFileSync(secretFile, randomBytes(32).toString('hex'), { mode: 0o600 });
export const SECRET = readFileSync(secretFile, 'utf8');

export const db = new DatabaseSync(path.join(DATA_DIR, 'caseboard.db'));
db.exec(`
PRAGMA journal_mode=WAL; PRAGMA foreign_keys=ON;
CREATE TABLE IF NOT EXISTS users(id TEXT PRIMARY KEY, email TEXT UNIQUE, name TEXT, pass TEXT);
CREATE TABLE IF NOT EXISTS sessions(token TEXT PRIMARY KEY, user_id TEXT REFERENCES users ON DELETE CASCADE, expires INTEGER);
CREATE TABLE IF NOT EXISTS cases(id TEXT PRIMARY KEY, name TEXT, description TEXT, categories TEXT, created INTEGER);
CREATE TABLE IF NOT EXISTS members(case_id TEXT REFERENCES cases ON DELETE CASCADE, user_id TEXT REFERENCES users ON DELETE CASCADE, role TEXT, PRIMARY KEY(case_id,user_id));
CREATE TABLE IF NOT EXISTS items(id TEXT PRIMARY KEY, case_id TEXT REFERENCES cases ON DELETE CASCADE, data TEXT, created INTEGER);
CREATE TABLE IF NOT EXISTS links(id TEXT PRIMARY KEY, case_id TEXT REFERENCES cases ON DELETE CASCADE, a TEXT REFERENCES items ON DELETE CASCADE, b TEXT REFERENCES items ON DELETE CASCADE, data TEXT);
CREATE TABLE IF NOT EXISTS files(id TEXT PRIMARY KEY, case_id TEXT REFERENCES cases ON DELETE CASCADE, name TEXT, mime TEXT);
CREATE TABLE IF NOT EXISTS history(id INTEGER PRIMARY KEY, case_id TEXT REFERENCES cases ON DELETE CASCADE, who TEXT, action TEXT, at INTEGER);
CREATE TABLE IF NOT EXISTS devices(token TEXT PRIMARY KEY, id TEXT, case_id TEXT REFERENCES cases ON DELETE CASCADE, user_id TEXT REFERENCES users ON DELETE CASCADE, can_move INTEGER, created INTEGER);
`);
export const get = (sql, ...p) => db.prepare(sql).get(...p);
export const all = (sql, ...p) => db.prepare(sql).all(...p);
export const run = (sql, ...p) => db.prepare(sql).run(...p);
