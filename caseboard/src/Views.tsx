// Linha do tempo e mapa (somente dados cadastrados pelo usuário).
import { useEffect, useRef } from 'react';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { Item, STATUS, ICONS, fmtDate } from './api';

export function Timeline({ items, onOpen }: { items: Item[]; onOpen?: (i: Item) => void }) {
  const dated = items.filter((i) => i.date).sort((a, b) => a.date!.localeCompare(b.date!));
  if (!dated.length) return <div className="empty">Nenhum cartão com data ainda.</div>;
  return (
    <ol className="timeline">
      {dated.map((i) => (
        <li key={i.id} className={`${i.status} ${i.alert ? 'alert' : ''}`} onClick={() => onOpen?.(i)}>
          <time>{fmtDate(i.date)}</time>
          <strong>{ICONS[i.type]} {i.title}</strong>
          <span className={`badge ${i.status}`}>{STATUS[i.status]}</span>
          {i.text && <p>{i.text}</p>}
        </li>
      ))}
    </ol>
  );
}

export function MapView({ items, onPick, onOpen }: { items: Item[]; onPick?: (lat: number, lng: number) => void; onOpen?: (i: Item) => void }) {
  const el = useRef<HTMLDivElement>(null), map = useRef<L.Map>(undefined), layer = useRef<L.LayerGroup>(undefined);
  const pick = useRef(onPick); pick.current = onPick;
  useEffect(() => {
    const m = L.map(el.current!).setView([-14.2, -51.9], 4);
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { attribution: '© OpenStreetMap', maxZoom: 19 }).addTo(m);
    m.on('click', (e: L.LeafletMouseEvent) => pick.current?.(+e.latlng.lat.toFixed(6), +e.latlng.wrap().lng.toFixed(6)));
    map.current = m; layer.current = L.layerGroup().addTo(m);
    return () => { m.remove(); };
  }, []);
  const placed = items.filter((i) => i.lat != null && i.lng != null);
  const key = JSON.stringify(placed.map((i) => [i.id, i.lat, i.lng, i.title, i.alert]));
  useEffect(() => {
    layer.current!.clearLayers();
    placed.forEach((i) => {
      const tip = document.createElement('span'); tip.textContent = i.title || 'Ponto';
      L.circleMarker([i.lat!, i.lng!], { radius: 10, color: i.alert ? '#ff5468' : '#35d0e6', fillOpacity: 0.7 })
        .bindTooltip(tip, { permanent: true, direction: 'top' }).on('click', () => onOpen?.(i)).addTo(layer.current!);
    });
    if (placed.length) map.current!.fitBounds(L.latLngBounds(placed.map((i) => [i.lat!, i.lng!])), { padding: [60, 60], maxZoom: 15 });
  }, [key]); // eslint-disable-line
  return <div ref={el} className="map" />;
}
