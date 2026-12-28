// Mural com pan, zoom (roda, pinça, teclado/controle remoto), arraste e conexões. Usado na TV e no celular.
import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { Case, Item, STATUS, TYPES, ICONS, fmtDate } from './api';

export const CARD_W = 240;
interface Props {
  data: Case; canMove: boolean; focus?: string; selected?: string;
  onMove?: (id: string, x: number, y: number) => void; onTap?: (item: Item) => void; onLink?: (id: string) => void;
}
type View = { x: number; y: number; k: number };
const clamp = (k: number) => Math.max(0.15, Math.min(2.5, k));

export function Card({ item, onOpen }: { item: Item; onOpen?: () => void }) {
  return (
    <article className={`card ${item.status} ${item.alert ? 'alert' : ''}`} onClick={onOpen}>
      <header><span className="type">{ICONS[item.type]} {TYPES[item.type]}</span><span className={`badge ${item.status}`}>{STATUS[item.status]}</span></header>
      {item.file?.mime.startsWith('image/') && <img src={item.file.url} alt={item.title} draggable={false} />}
      <h3>{item.alert && <span className="flag">⚑ </span>}{item.title}</h3>
      {item.text && <p>{item.text}</p>}
      {item.file && !item.file.mime.startsWith('image/') && <div className="doc">▤ {item.file.name}</div>}
      <footer>{item.category && <span>{item.category}</span>}{item.date && <time>{fmtDate(item.date)}</time>}</footer>
    </article>
  );
}

export function Board({ data, canMove, focus, selected, onMove, onTap, onLink }: Props) {
  const root = useRef<HTMLDivElement>(null);
  const [view, setView] = useState<View>({ x: 40, y: 40, k: 1 });
  const [drag, setDrag] = useState<{ id: string; x: number; y: number } | null>(null);
  const [heights, setHeights] = useState<Record<string, number>>({});
  const pointers = useRef(new Map<number, { x: number; y: number }>());
  const gesture = useRef<{ id?: string; moved: number; ox: number; oy: number }>({ moved: 0, ox: 0, oy: 0 });
  const cards = data.items.filter((i) => i.type !== 'grupo');
  const pos = (i: Item) => (drag?.id === i.id ? drag : i);
  const h = (id: string) => heights[id] ?? 150;

  useLayoutEffect(() => {
    const next: Record<string, number> = {};
    root.current?.querySelectorAll<HTMLElement>('[data-id]').forEach((el) => (next[el.dataset.id!] = el.offsetHeight));
    if (JSON.stringify(next) !== JSON.stringify(heights)) setHeights(next);
  });

  const fit = () => {
    const el = root.current!; if (!cards.length) return setView({ x: 40, y: 40, k: 1 });
    const minX = Math.min(...cards.map((c) => c.x)), minY = Math.min(...cards.map((c) => c.y));
    const w = Math.max(...cards.map((c) => c.x + CARD_W)) - minX, hh = Math.max(...cards.map((c) => c.y + h(c.id))) - minY;
    const k = clamp(Math.min((el.clientWidth - 80) / w, (el.clientHeight - 160) / hh, 1.2));
    setView({ k, x: (el.clientWidth - w * k) / 2 - minX * k, y: (el.clientHeight - hh * k) / 2 - minY * k });
  };
  // enquadra ao abrir e quando surgem cartões novos
  const measured = cards.every((c) => heights[c.id]);
  useEffect(() => { if (measured) fit(); }, [cards.length, measured]); // eslint-disable-line
  useEffect(() => {
    const i = cards.find((c) => c.id === focus), el = root.current;
    if (i && el) setView({ k: 1.2, x: el.clientWidth / 2 - (i.x + CARD_W / 2) * 1.2, y: el.clientHeight / 2 - (i.y + h(i.id) / 2) * 1.2 });
  }, [focus]); // eslint-disable-line

  const zoom = (factor: number, cx?: number, cy?: number) => setView((v) => {
    const el = root.current!, k = clamp(v.k * factor), px = cx ?? el.clientWidth / 2, py = cy ?? el.clientHeight / 2;
    return { k, x: px - ((px - v.x) / v.k) * k, y: py - ((py - v.y) / v.k) * k };
  });
  const local = (x: number, y: number) => { const r = root.current!.getBoundingClientRect(); return { x: x - r.left, y: y - r.top }; };
  useEffect(() => {
    const el = root.current!;
    const wheel = (e: WheelEvent) => { e.preventDefault(); const p = local(e.clientX, e.clientY); zoom(Math.exp(-e.deltaY * 0.0015), p.x, p.y); };
    const key = (e: KeyboardEvent) => {
      if ((e.target as HTMLElement).closest('input,textarea,select,button')) return;
      const pan: Record<string, [number, number]> = { ArrowLeft: [80, 0], ArrowRight: [-80, 0], ArrowUp: [0, 80], ArrowDown: [0, -80] };
      if (pan[e.key]) setView((v) => ({ ...v, x: v.x + pan[e.key][0], y: v.y + pan[e.key][1] }));
      else if (e.key === '+' || e.key === '=') zoom(1.2);
      else if (e.key === '-') zoom(1 / 1.2);
      else if (e.key === '0') fit();
    };
    el.addEventListener('wheel', wheel, { passive: false }); window.addEventListener('keydown', key);
    return () => { el.removeEventListener('wheel', wheel); window.removeEventListener('keydown', key); };
  });

  const down = (e: React.PointerEvent) => {
    if ((e.target as HTMLElement).closest('.tools,.link-label')) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    pointers.current.set(e.pointerId, local(e.clientX, e.clientY));
    const id = (e.target as HTMLElement).closest<HTMLElement>('[data-id]')?.dataset.id;
    const item = cards.find((c) => c.id === id);
    gesture.current = pointers.current.size === 1 ? { id, moved: 0, ox: item?.x ?? 0, oy: item?.y ?? 0 } : { moved: 99, ox: 0, oy: 0 };
    setDrag(null);
  };
  const move = (e: React.PointerEvent) => {
    const prev = pointers.current.get(e.pointerId); if (!prev) return;
    const p = local(e.clientX, e.clientY), dx = p.x - prev.x, dy = p.y - prev.y;
    if (pointers.current.size === 2) { // pinça
      const other = [...pointers.current].find(([k]) => k !== e.pointerId)![1];
      const before = Math.hypot(prev.x - other.x, prev.y - other.y), after = Math.hypot(p.x - other.x, p.y - other.y);
      if (before) zoom(after / before, (p.x + other.x) / 2, (p.y + other.y) / 2);
    } else {
      const g = gesture.current; g.moved += Math.abs(dx) + Math.abs(dy);
      if (g.id && canMove) {
        g.ox += dx / view.k; g.oy += dy / view.k;
        if (g.moved > 6) setDrag({ id: g.id, x: g.ox, y: g.oy });
      } else setView((v) => ({ ...v, x: v.x + dx, y: v.y + dy }));
    }
    pointers.current.set(e.pointerId, p);
  };
  const up = (e: React.PointerEvent) => {
    if (!pointers.current.delete(e.pointerId)) return;
    const g = gesture.current, item = cards.find((c) => c.id === g.id);
    if (item && g.moved <= 6 && e.type === 'pointerup') onTap?.(item);
    if (drag) { onMove?.(drag.id, Math.round(drag.x), Math.round(drag.y)); setTimeout(() => setDrag(null), 600); }
  };

  const center = (i: Item) => ({ x: pos(i).x + CARD_W / 2, y: pos(i).y + h(i.id) / 2 });
  const lines = data.links.flatMap((l) => {
    const a = cards.find((c) => c.id === l.a), b = cards.find((c) => c.id === l.b);
    if (!a || !b) return [];
    const p = center(a), q = center(b), dx = q.x - p.x, dy = q.y - p.y;
    // a seta termina na borda do cartão de destino
    const t = Math.min(1, Math.min((CARD_W / 2 + 8) / Math.abs(dx || 1), (h(b.id) / 2 + 8) / Math.abs(dy || 1)));
    return [{ ...l, p, q: { x: q.x - dx * t, y: q.y - dy * t }, m: { x: (p.x + q.x) / 2, y: (p.y + q.y) / 2 } }];
  });

  return (
    <div ref={root} className="board" onPointerDown={down} onPointerMove={move} onPointerUp={up} onPointerCancel={up}
      style={{ backgroundPosition: `${view.x}px ${view.y}px`, backgroundSize: `${40 * view.k}px ${40 * view.k}px` }}>
      <div className="world" style={{ transform: `translate(${view.x}px,${view.y}px) scale(${view.k})` }}>
        {data.items.filter((g) => g.type === 'grupo').map((g) => {
          const m = cards.filter((c) => c.groupId === g.id); if (!m.length) return null;
          const x = Math.min(...m.map((c) => pos(c).x)) - 20, y = Math.min(...m.map((c) => pos(c).y)) - 48;
          return <div key={g.id} className="group" style={{ left: x, top: y, width: Math.max(...m.map((c) => pos(c).x)) + CARD_W + 20 - x, height: Math.max(...m.map((c) => pos(c).y + h(c.id))) + 20 - y }}><b>{g.title}</b></div>;
        })}
        <svg className="wires">
          <defs><marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto"><path d="M0 0L10 5L0 10z" fill="context-stroke" /></marker></defs>
          {lines.map((l) => <line key={l.id} className={l.status} x1={l.p.x} y1={l.p.y} x2={l.q.x} y2={l.q.y} markerEnd={l.arrow ? 'url(#arrow)' : undefined} />)}
        </svg>
        {cards.map((c) => (
          <div key={c.id} data-id={c.id} className={`pin ${selected === c.id || focus === c.id ? 'selected' : ''}`} style={{ left: pos(c).x, top: pos(c).y, width: CARD_W }}>
            <Card item={c} />
          </div>
        ))}
        {lines.map((l) => (
          <button key={l.id} className={`link-label ${l.status}`} style={{ left: l.m.x, top: l.m.y }} onClick={() => onLink?.(l.id)}>
            {l.label || STATUS[l.status]}
          </button>
        ))}
      </div>
      {!cards.length && <div className="empty">O mural está vazio. Adicione evidências pelo celular.</div>}
      <div className="tools">
        <button onClick={() => zoom(1.2)} aria-label="Aumentar zoom">+</button>
        <button onClick={() => zoom(1 / 1.2)} aria-label="Diminuir zoom">−</button>
        <button onClick={fit} aria-label="Enquadrar tudo">⛶</button>
      </div>
    </div>
  );
}
