// Interface da TV: mostra QR/código e, depois de pareada, o mural em tela cheia.
import { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { api, useCase } from './api';
import { Board } from './Board';
import { Timeline, MapView } from './Views';

const KEY = 'cb.tv';
export default function TV() {
  const [pair, setPair] = useState<{ token: string; caseId: string } | null>(() => JSON.parse(localStorage.getItem(KEY) || 'null'));
  const forget = () => { localStorage.removeItem(KEY); setPair(null); };
  if (!pair) return <Pairing onPaired={(p) => { localStorage.setItem(KEY, JSON.stringify(p)); setPair(p); }} />;
  return <Wall {...pair} forget={forget} />;
}

function Pairing({ onPaired }: { onPaired: (p: { token: string; caseId: string }) => void }) {
  const [state, setState] = useState<{ code: string; secret: string; qr: string; url: string }>();
  const [error, setError] = useState('');
  const [round, setRound] = useState(0);
  useEffect(() => {
    let stop = false, timer = 0;
    (async () => {
      try {
        const info = await api('/info');
        const { code, secret } = await api('/pair', null, 'POST', {});
        const isLocal = ['localhost', '127.0.0.1'].includes(location.hostname);
        const base = info.publicUrl || (isLocal && info.lanUrl) || location.origin;
        const url = `${base}/?parear=${code}`;
        const qr = await QRCode.toDataURL(url, { margin: 1, width: 640 });
        if (stop) return;
        setState({ code, secret, qr, url }); setError('');
        const poll = async () => {
          try { const r = await api('/pair/status', null, 'POST', { code, secret }); if (r.token) return onPaired(r); }
          catch (e: any) { if (e.status === 410) return !stop && setRound((n) => n + 1); setError(e.message); }
          if (!stop) timer = window.setTimeout(poll, 1500);
        };
        poll();
      } catch (e: any) { setError(e.message); timer = window.setTimeout(() => setRound((n) => n + 1), 5000); }
    })();
    return () => { stop = true; clearTimeout(timer); };
  }, [round]); // eslint-disable-line
  return (
    <main className="pairing">
      <div className="glass">
        <h1>Case<em>Board</em></h1>
        {state ? <>
          <img src={state.qr} alt="QR Code de pareamento" />
          <p>Escaneie com o celular, ou abra o CaseBoard e digite o código</p>
          <div className="code" data-testid="code">{state.code}</div>
          <small>{state.url}</small>
        </> : <p>Gerando código…</p>}
        {error && <p className="error">{error}</p>}
      </div>
    </main>
  );
}

function Wall({ token, caseId, forget }: { token: string; caseId: string; forget: () => void }) {
  const [view, setView] = useState('mural');
  const [focus, setFocus] = useState('');
  const { data, error, online, reload } = useCase(caseId, token, (c) => {
    if (c.view) setView(c.view);
    setFocus(''); if (c.focus) setTimeout(() => setFocus(c.focus), 50);
  });
  const revoked = error && [401, 403].includes(error.status);
  useEffect(() => { if (revoked) forget(); }, [revoked]); // eslint-disable-line
  if (!data) return <div className="empty">{error ? error.message : 'Carregando mural…'}</div>;
  return (
    <main className="tv">
      <header className="glass">
        <h1>{data.name}</h1>
        <nav>{[['mural', 'Mural'], ['tempo', 'Linha do tempo'], ['mapa', 'Mapa']].map(([k, l]) => <button key={k} className={view === k ? 'on' : ''} onClick={() => setView(k)}>{l}</button>)}</nav>
        <span className={`dot ${online ? 'ok' : ''}`}>{online ? 'Ao vivo' : 'Reconectando…'}</span>
        <button onClick={() => document.fullscreenElement ? document.exitFullscreen() : document.documentElement.requestFullscreen?.()}>Tela cheia</button>
        <button onClick={forget}>Sair</button>
      </header>
      <section>
        {view === 'mural' && <Board data={data} canMove={data.canMove} focus={focus}
          onMove={(id, x, y) => api(`/cases/${caseId}/items/${id}`, token, 'PATCH', { x, y }).catch(reload)} />}
        {view === 'tempo' && <Timeline items={data.items} />}
        {view === 'mapa' && <MapView items={data.items} />}
      </section>
    </main>
  );
}
