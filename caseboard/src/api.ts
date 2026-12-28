// Cliente HTTP, tipos e hook de sincronização em tempo real.
import { useCallback, useEffect, useRef, useState } from 'react';

export type Status = 'fato' | 'hipotese' | 'nao_verificado';
export type Type = 'nota' | 'imagem' | 'documento' | 'pessoa' | 'organizacao' | 'local' | 'grupo';
export interface Item {
  id: string; type: Type; status: Status; title: string; text?: string; category?: string; date?: string; source?: string;
  alert?: boolean; x: number; y: number; lat?: number | null; lng?: number | null; groupId?: string; fileId?: string;
  created: number; file?: { name: string; mime: string; url: string } | null;
}
export interface Link { id: string; a: string; b: string; label: string; status: Status; arrow: boolean }
export interface Case {
  id: string; name: string; description: string; created: number; categories: string[]; role: string; canMove: boolean;
  items: Item[]; links: Link[]; history: { who: string; action: string; at: number }[];
  members: { id: string; name: string; email: string; role: string }[]; devices: { id: string; can_move: number; created: number }[];
}
export const STATUS: Record<Status, string> = { fato: 'Fato documentado', hipotese: 'Hipótese', nao_verificado: 'Não verificado' };
export const TYPES: Record<Type, string> = { nota: 'Nota', imagem: 'Imagem', documento: 'Documento', pessoa: 'Pessoa', organizacao: 'Organização', local: 'Local', grupo: 'Grupo' };
export const ICONS: Record<Type, string> = { nota: '✎', imagem: '▣', documento: '▤', pessoa: '●', organizacao: '◆', local: '⌖', grupo: '⬚' };
export const fmtDate = (d?: string) => (d ? new Date(d.length === 10 ? d + 'T00:00' : d).toLocaleString('pt-BR', d.length === 10 ? { dateStyle: 'medium' } : { dateStyle: 'medium', timeStyle: 'short' }) : '');

export class ApiError extends Error { constructor(message: string, public status: number) { super(message); } }
export async function api<T = any>(path: string, token?: string | null, method = 'GET', body?: unknown): Promise<T> {
  const form = body instanceof FormData;
  let res: Response;
  try {
    res = await fetch('/api' + path, {
      method,
      headers: { ...(token && { Authorization: `Bearer ${token}` }), ...(body && !form ? { 'Content-Type': 'application/json' } : {}) },
      body: form ? body : body ? JSON.stringify(body) : undefined,
    });
  } catch { throw new ApiError('Sem conexão com o servidor.', 0); }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new ApiError(data.error || 'Falha na requisição.', res.status);
  return data;
}

type TvCommand = { view: string; focus: string };
/** Mantém a investigação atualizada: o servidor avisa via WebSocket e o cliente rebusca. Reconecta sozinho. */
export function useCase(caseId: string, token: string, onTv?: (c: TvCommand) => void) {
  const [data, setData] = useState<Case | null>(null);
  const [error, setError] = useState<ApiError | null>(null);
  const [online, setOnline] = useState(false);
  const ws = useRef<WebSocket>(undefined);
  const tv = useRef(onTv); tv.current = onTv;
  const seq = useRef(0);
  const reload = useCallback(async () => {
    const n = ++seq.current;
    try { const d = await api<Case>('/cases/' + caseId, token); if (n === seq.current) { setData(d); setError(null); } }
    catch (e) { if (n === seq.current) setError(e as ApiError); }
  }, [caseId, token]);
  useEffect(() => {
    let closed = false, timer = 0;
    const connect = () => {
      const s = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`);
      ws.current = s;
      s.onopen = () => { setOnline(true); s.send(JSON.stringify({ type: 'join', token, caseId })); };
      s.onmessage = (e) => { const m = JSON.parse(e.data); if (m.type === 'changed') reload(); if (m.type === 'tv') tv.current?.(m); };
      s.onclose = (e) => { setOnline(false); if (closed) return; if (e.code === 4003) reload(); else timer = window.setTimeout(connect, 1500); };
    };
    reload(); connect();
    return () => { closed = true; clearTimeout(timer); ws.current?.close(); };
  }, [caseId, token, reload]);
  const sendTv = (view: string, focus = '') => ws.current?.readyState === 1 && ws.current.send(JSON.stringify({ type: 'tv', view, focus }));
  return { data, error, online, reload, sendTv };
}
