import { useState } from 'react';
import { createRoot } from 'react-dom/client';
import TV from './TV';
import { Home, Login, Session } from './Control';
import './styles.css';

function App() {
  const [session, setSession] = useState<Session | null>(() => JSON.parse(localStorage.getItem('cb.session') || 'null'));
  if (location.pathname === '/tv') return <TV />;
  if (!session) return <Login onLogin={(s) => { localStorage.setItem('cb.session', JSON.stringify(s)); setSession(s); }} />;
  return <Home session={session} logout={() => { fetch('/api/logout', { method: 'POST', headers: { Authorization: `Bearer ${session.token}` } }).catch(() => {}); localStorage.removeItem('cb.session'); setSession(null); }} />;
}
createRoot(document.getElementById('root')!).render(<App />);
