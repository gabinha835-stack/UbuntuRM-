// Central de controle (celular/tablet).
import { FormEvent, useEffect, useState } from 'react';
import { api, useCase, Case, Item, Type, Status, STATUS, TYPES, fmtDate } from './api';
import { Board, Card } from './Board';
import { Timeline, MapView } from './Views';

export interface Session { token: string; user: { id: string; name: string; email: string } }
type Run = (fn: () => Promise<unknown>) => Promise<boolean>;

function useAction() {
  const [error, setError] = useState(''); const [busy, setBusy] = useState(false);
  const run: Run = async (fn) => {
    setBusy(true); setError('');
    try { await fn(); return true; } catch (e: any) { setError(e.message); return false; } finally { setBusy(false); }
  };
  return { run, busy, error, setError };
}
const Toast = ({ msg, close }: { msg: string; close: () => void }) => (msg ? <button className="toast" role="alert" onClick={close}>{msg} ✕</button> : null);
const Sheet = ({ title, close, children }: { title: string; close: () => void; children: React.ReactNode }) => (
  <div className="overlay" onClick={(e) => e.target === e.currentTarget && close()}>
    <div className="sheet glass" role="dialog" aria-label={title}><header><h2>{title}</h2><button onClick={close} aria-label="Fechar">✕</button></header>{children}</div>
  </div>
);
const values = (e: FormEvent<HTMLFormElement>) => { e.preventDefault(); return Object.fromEntries(new FormData(e.currentTarget)) as Record<string, string>; };

export function Login({ onLogin }: { onLogin: (s: Session) => void }) {
  const [register, setRegister] = useState(false);
  const { run, busy, error } = useAction();
  return (
    <main className="pairing">
      <form className="glass" onSubmit={(e) => { const v = values(e); run(async () => onLogin(await api(register ? '/register' : '/login', null, 'POST', v))); }}>
        <h1>Case<em>Board</em></h1>
        {register && <input name="name" placeholder="Seu nome" required autoComplete="name" />}
        <input name="email" type="email" placeholder="E-mail" required autoComplete="email" />
        <input name="password" type="password" placeholder="Senha (8+ caracteres)" minLength={8} required autoComplete={register ? 'new-password' : 'current-password'} />
        {error && <p className="error">{error}</p>}
        <button className="primary" disabled={busy}>{busy ? 'Aguarde…' : register ? 'Criar conta' : 'Entrar'}</button>
        <button type="button" className="ghost" onClick={() => setRegister(!register)}>{register ? 'Já tenho conta' : 'Criar uma conta'}</button>
        <a href="/tv">Usar este aparelho como TV</a>
      </form>
    </main>
  );
}

type Summary = { id: string; name: string; description: string; created: number; role: string; count: number };
export function Home({ session, logout }: { session: Session; logout: () => void }) {
  const [cases, setCases] = useState<Summary[] | null>(null);
  const [open, setOpen] = useState(() => new URLSearchParams(location.search).get('caso') || '');
  const [code, setCode] = useState(() => new URLSearchParams(location.search).get('parear') || '');
  const [creating, setCreating] = useState(false);
  const { run, busy, error, setError } = useAction();
  const load = () => run(async () => setCases(await api('/cases', session.token).catch((e) => { if (e.status === 401) logout(); throw e; })));
  useEffect(() => { if (!open) load(); }, [open]); // eslint-disable-line
  if (open) return <Workspace caseId={open} session={session} back={() => setOpen('')} />;
  const pairDone = () => { setCode(''); history.replaceState(null, '', '/'); };
  return (
    <main className="page">
      <header className="top"><div><small>Olá, {session.user.name}</small><h1>Investigações</h1></div><button onClick={logout}>Sair</button></header>
      <button className="primary wide" onClick={() => setCreating(true)}>+ Nova investigação</button>
      {!cases ? <p className="empty">Carregando…</p> : !cases.length ? <p className="empty">Nenhuma investigação ainda.</p> :
        cases.map((c) => (
          <button key={c.id} className="row" onClick={() => setOpen(c.id)}>
            <strong>{c.name}</strong><span>{c.description}</span>
            <small>{c.count} cartões · criada em {new Date(c.created).toLocaleDateString('pt-BR')} · {c.role === 'owner' ? 'sua' : c.role === 'editor' ? 'pode editar' : 'somente leitura'}</small>
          </button>
        ))}
      {creating && <Sheet title="Nova investigação" close={() => setCreating(false)}>
        <form onSubmit={(e) => { const v = values(e); run(async () => { const r = await api('/cases', session.token, 'POST', v); setCreating(false); setOpen(r.id); }); }}>
          <input name="name" placeholder="Nome" required maxLength={100} /><textarea name="description" placeholder="Descrição" rows={3} />
          <button className="primary" disabled={busy}>Criar</button>
        </form>
      </Sheet>}
      {code && cases && <Sheet title="Conectar TV" close={pairDone}>
        <p>Confirme que o código <b className="code small">{code}</b> é o mesmo que aparece na sua TV.</p>
        {!cases.length ? <p>Crie uma investigação primeiro e escaneie novamente.</p> :
          <PairForm cases={cases} code={code} busy={busy} submit={(v) => run(async () => { await api('/pair/approve', session.token, 'POST', v); pairDone(); setOpen(v.caseId); })} />}
      </Sheet>}
      <Toast msg={error} close={() => setError('')} />
    </main>
  );
}

function PairForm({ cases, code, busy, submit }: { cases: { id: string; name: string }[]; code?: string; busy: boolean; submit: (v: { code: string; caseId: string; canMove: boolean }) => void }) {
  return (
    <form onSubmit={(e) => { const v = values(e); submit({ code: (code || v.code).toUpperCase(), caseId: v.caseId, canMove: !!v.canMove }); }}>
      {!code && <input name="code" placeholder="Código da TV" required maxLength={6} autoCapitalize="characters" />}
      <label>Investigação a exibir<select name="caseId">{cases.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</select></label>
      <label className="check"><input type="checkbox" name="canMove" /> Permitir mover cartões pela TV</label>
      <button className="primary" disabled={busy}>Conectar</button>
    </form>
  );
}

const TABS = [['cartoes', 'Evidências'], ['mural', 'Mural'], ['tempo', 'Tempo'], ['mapa', 'Mapa'], ['gerir', 'Gerir']];
function Workspace({ caseId, session, back }: { caseId: string; session: Session; back: () => void }) {
  const { data, error, online, reload, sendTv } = useCase(caseId, session.token);
  const [tab, setTab] = useState('cartoes');
  const [editing, setEditing] = useState<Item | 'new' | null>(null);
  const [query, setQuery] = useState(''), [type, setType] = useState(''), [status, setStatus] = useState('');
  const [connect, setConnect] = useState<{ a?: string; b?: string } | null>(null);
  const action = useAction();
  if (!data) return <div className="empty">{error ? <>{error.message} <button onClick={back}>Voltar</button></> : 'Carregando…'}</div>;
  const canEdit = data.role !== 'viewer';
  const req = (path: string, method: string, body?: unknown) => action.run(async () => { await api(`/cases/${caseId}${path}`, session.token, method, body); await reload(); });
  const q = query.toLowerCase();
  const found = data.items.filter((i) => (!type || i.type === type) && (!status || i.status === status) && [i.title, i.text, i.category, i.source, i.file?.name].join(' ').toLowerCase().includes(q));
  const tvView = (t: string) => { setTab(t); if (['mural', 'tempo', 'mapa'].includes(t)) sendTv(t); };
  const tap = (i: Item) => {
    if (!connect) return setEditing(i);
    if (!connect.a) setConnect({ a: i.id }); else if (connect.a !== i.id) setConnect({ a: connect.a, b: i.id });
  };
  return (
    <main className={`workspace ${tab === 'mural' || tab === 'mapa' ? 'full' : ''}`}>
      <header className="top">
        <button onClick={back} aria-label="Voltar">‹</button>
        <div><h1>{data.name}</h1><small className={`dot ${online ? 'ok' : ''}`}>{online ? 'Sincronizado' : 'Reconectando…'}</small></div>
      </header>
      {tab === 'cartoes' && <>
        <input type="search" placeholder="Pesquisar evidências" value={query} onChange={(e) => setQuery(e.target.value)} />
        <div className="filters">
          <select value={type} onChange={(e) => setType(e.target.value)} aria-label="Tipo"><option value="">Todos os tipos</option>{Object.entries(TYPES).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
          <select value={status} onChange={(e) => setStatus(e.target.value)} aria-label="Classificação"><option value="">Classificação</option>{Object.entries(STATUS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
        </div>
        <div className="grid">{found.map((i) => <Card key={i.id} item={i} onOpen={() => setEditing(i)} />)}</div>
        {!found.length && <p className="empty">{data.items.length ? 'Nada encontrado.' : 'Adicione a primeira evidência.'}</p>}
      </>}
      {tab === 'mural' && <div className="stage">
        {canEdit && <div className="connectbar glass">
          <button className={connect ? 'on' : ''} onClick={() => setConnect(connect ? null : {})}>{connect ? 'Cancelar' : '⌁ Conectar cartões'}</button>
          {connect && <span>{connect.a ? 'Toque no destino' : 'Toque na origem'}</span>}
        </div>}
        <Board data={data} canMove={canEdit && !connect} selected={connect?.a} onTap={tap}
          onMove={(id, x, y) => req(`/items/${id}`, 'PATCH', { x, y })}
          onLink={(id) => canEdit && confirm('Remover esta conexão?') && req(`/links/${id}`, 'DELETE')} />
      </div>}
      {tab === 'tempo' && <Timeline items={data.items} onOpen={setEditing} />}
      {tab === 'mapa' && <div className="stage"><MapView items={data.items} onOpen={setEditing} /></div>}
      {tab === 'gerir' && <Manage data={data} session={session} req={req} action={action} back={back} />}
      {canEdit && tab === 'cartoes' && <button className="fab" onClick={() => setEditing('new')}>+ Evidência</button>}
      <nav className="tabs glass">{TABS.map(([k, l]) => <button key={k} className={tab === k ? 'on' : ''} onClick={() => tvView(k)}>{l}</button>)}</nav>
      {editing && <Editor data={data} token={session.token} item={editing === 'new' ? null : data.items.find((i) => i.id === editing.id) ?? editing}
        close={() => setEditing(null)} reload={reload} showOnTv={(id) => sendTv('mural', id)} />}
      {connect?.b && <Sheet title="Nova conexão" close={() => setConnect(null)}>
        <p>{data.items.find((i) => i.id === connect.a)?.title} → {data.items.find((i) => i.id === connect.b)?.title}</p>
        <form onSubmit={async (e) => { const v = values(e); if (await req('/links', 'POST', { a: connect.a, b: connect.b, label: v.label, status: v.status, arrow: !!v.arrow })) setConnect(null); }}>
          <input name="label" placeholder="Relação (ex.: ligou para)" maxLength={80} />
          <StatusSelect />
          <label className="check"><input type="checkbox" name="arrow" defaultChecked /> Com seta</label>
          <button className="primary">Conectar</button>
        </form>
      </Sheet>}
      <Toast msg={action.error || (error?.message ?? '')} close={() => action.setError('')} />
    </main>
  );
}

const StatusSelect = ({ value }: { value?: Status }) => (
  <label>Classificação<select name="status" defaultValue={value || 'nao_verificado'}>{Object.entries(STATUS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></label>
);

function Editor({ data, token, item, close, reload, showOnTv }: { data: Case; token: string; item: Item | null; close: () => void; reload: () => Promise<void>; showOnTv: (id: string) => void }) {
  const [initial] = useState(item); // salva somente o que este usuário alterou
  const [type, setType] = useState<Type>(item?.type || 'nota');
  const [point, setPoint] = useState<{ lat: string; lng: string }>({ lat: String(item?.lat ?? ''), lng: String(item?.lng ?? '') });
  const [pickMap, setPickMap] = useState(false);
  const { run, busy, error } = useAction();
  const canEdit = data.role !== 'viewer';
  const base = `/cases/${data.id}`;
  const save = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const fd = new FormData(e.currentTarget), v = Object.fromEntries(fd) as Record<string, any>;
    const file = fd.get('file') as File; delete v.file;
    v.alert = !!v.alert;
    if (type === 'local') Object.assign(v, { lat: point.lat === '' ? null : +point.lat, lng: point.lng === '' ? null : +point.lng });
    run(async () => {
      if (file?.size) {
        const up = new FormData(); up.append('file', file);
        v.fileId = (await api(`${base}/files`, token, 'POST', up)).fileId;
      }
      if (initial) {
        const changed = Object.fromEntries(Object.entries(v).filter(([k, val]) => val !== ((initial as any)[k] ?? (k === 'alert' ? false : k === 'lat' || k === 'lng' ? null : ''))));
        if (Object.keys(changed).length) await api(`${base}/items/${initial.id}`, token, 'PATCH', changed);
      } else await api(`${base}/items`, token, 'POST', v);
      await reload(); close();
    });
  };
  const links = data.links.filter((l) => l.a === item?.id || l.b === item?.id);
  return (
    <Sheet title={item ? 'Cartão' : 'Novo cartão'} close={close}>
      <form onSubmit={save}>
        <fieldset disabled={!canEdit || busy}>
          <label>Tipo<select name="type" value={type} onChange={(e) => setType(e.target.value as Type)}>{Object.entries(TYPES).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></label>
          <input name="title" placeholder="Título" defaultValue={item?.title} required maxLength={140} />
          <textarea name="text" placeholder="Anotações" rows={4} defaultValue={item?.text} />
          {type !== 'grupo' && <>
            <StatusSelect value={item?.status} />
            <input name="source" placeholder="Fonte (de onde veio a informação)" defaultValue={item?.source} />
            <label>Categoria<select name="category" defaultValue={item?.category || ''}><option value="">Sem categoria</option>{data.categories.map((c) => <option key={c}>{c}</option>)}</select></label>
            <label>Data e hora<input type="datetime-local" name="date" defaultValue={item?.date} /></label>
            <label>Grupo<select name="groupId" defaultValue={item?.groupId || ''}><option value="">Nenhum</option>{data.items.filter((g) => g.type === 'grupo').map((g) => <option key={g.id} value={g.id}>{g.title}</option>)}</select></label>
            <label>Imagem ou documento (até 20 MB)<input type="file" name="file" /></label>
            {item?.file && <a href={item.file.url} target="_blank" rel="noreferrer">Abrir {item.file.name}</a>}
            {type === 'local' && <>
              <div className="filters">
                <input placeholder="Latitude" inputMode="decimal" type="number" step="any" value={point.lat} onChange={(e) => setPoint({ ...point, lat: e.target.value })} />
                <input placeholder="Longitude" inputMode="decimal" type="number" step="any" value={point.lng} onChange={(e) => setPoint({ ...point, lng: e.target.value })} />
              </div>
              <button type="button" onClick={() => setPickMap(!pickMap)}>⌖ Marcar no mapa</button>
              {pickMap && <div className="picker"><MapView items={point.lat && point.lng ? [{ id: 'p', title: 'Local', lat: +point.lat, lng: +point.lng } as Item] : []} onPick={(lat, lng) => setPoint({ lat: String(lat), lng: String(lng) })} /></div>}
            </>}
            <label className="check"><input type="checkbox" name="alert" defaultChecked={item?.alert} /> Marcar com alerta vermelho</label>
          </>}
        </fieldset>
        {error && <p className="error">{error}</p>}
        {canEdit && <button className="primary" disabled={busy}>{busy ? 'Salvando…' : 'Salvar'}</button>}
      </form>
      {item && <>
        {links.map((l) => <p key={l.id} className="linkrow">⌁ {data.items.find((i) => i.id === (l.a === item.id ? l.b : l.a))?.title} <span className={`badge ${l.status}`}>{STATUS[l.status]}</span>{l.label}
          {canEdit && <button onClick={() => run(async () => { await api(`${base}/links/${l.id}`, token, 'DELETE'); await reload(); })}>Remover</button>}</p>)}
        <div className="filters">
          {item.type !== 'grupo' && <button onClick={() => { showOnTv(item.id); close(); }}>Destacar na TV</button>}
          {canEdit && <button className="danger" onClick={() => confirm('Excluir este cartão?') && run(async () => { await api(`${base}/items/${item.id}`, token, 'DELETE'); await reload(); close(); })}>Excluir</button>}
        </div>
      </>}
    </Sheet>
  );
}

function Manage({ data, session, req, action, back }: { data: Case; session: Session; req: (p: string, m: string, b?: unknown) => Promise<boolean>; action: ReturnType<typeof useAction>; back: () => void }) {
  const canEdit = data.role !== 'viewer', owner = data.role === 'owner';
  return (
    <div className="manage">
      {canEdit && <section><h2>Conectar TV</h2><p>Abra <b>{location.host}/tv</b> na TV e digite o código.</p>
        <PairForm cases={[data]} busy={action.busy} submit={(v) => action.run(() => api('/pair/approve', session.token, 'POST', v))} />
        {data.devices.map((d) => <p key={d.id} className="linkrow">TV conectada em {new Date(d.created).toLocaleString('pt-BR')}{d.can_move ? ' · move cartões' : ''}<button onClick={() => req(`/devices/${d.id}`, 'DELETE')}>Desconectar</button></p>)}
      </section>}
      {canEdit && <section><h2>Dados da investigação</h2>
        <p><small>Criada em {new Date(data.created).toLocaleDateString('pt-BR')}</small></p>
        <form onSubmit={(e) => { const v = values(e); req('', 'PATCH', { name: v.name, description: v.description, categories: v.categories.split(',') }); }}>
          <input name="name" defaultValue={data.name} required />
          <textarea name="description" defaultValue={data.description} placeholder="Descrição" />
          <label>Categorias (separadas por vírgula)<textarea name="categories" defaultValue={data.categories.join(', ')} /></label>
          <button>Salvar</button>
        </form>
      </section>}
      <section><h2>Acesso</h2>
        {data.members.map((m) => <p key={m.id} className="linkrow">{m.name} · {{ owner: 'dono', editor: 'edita', viewer: 'visualiza' }[m.role]}
          {owner && m.role !== 'owner' && <button onClick={() => req('/members', 'POST', { email: m.email, role: 'remove' })}>Remover</button>}</p>)}
        {owner && <form onSubmit={(e) => { const v = values(e); req('/members', 'POST', v); }}>
          <input name="email" type="email" placeholder="E-mail de quem já tem conta" required />
          <select name="role" aria-label="Permissão"><option value="viewer">Pode visualizar</option><option value="editor">Pode editar</option></select>
          <button>Compartilhar</button>
        </form>}
      </section>
      <section><h2>Histórico</h2><ul className="history">{data.history.map((h, i) => <li key={i}><small>{fmtDate(new Date(h.at - new Date().getTimezoneOffset() * 6e4).toISOString().slice(0, 16))}</small> <b>{h.who}</b> {h.action}</li>)}</ul></section>
      {owner && <button className="danger wide" onClick={async () => { if (confirm('Excluir a investigação e todos os arquivos? Não há como desfazer.') && await req('', 'DELETE')) back(); }}>Excluir investigação</button>}
    </div>
  );
}
