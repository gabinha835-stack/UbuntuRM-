export interface ThemeStyle {
  id: string;
  name: string;
  primary: string;         // e.g. 'bg-emerald-600'
  hover: string;           // e.g. 'hover:bg-emerald-700'
  text: string;            // e.g. 'text-emerald-600'
  border: string;          // e.g. 'border-emerald-500'
  borderLight: string;     // e.g. 'border-emerald-200'
  background: string;      // e.g. 'bg-emerald-50'
  badge: string;           // e.g. 'bg-emerald-100 text-emerald-800'
  accent: string;          // e.g. 'bg-emerald-600'
  focusRing: string;       // e.g. 'focus:ring-emerald-500 focus:border-emerald-500'
  focusRingOnly: string;   // e.g. 'focus:ring-emerald-500'
  gradient: string;        // e.g. 'from-emerald-600 to-emerald-800'
  gradientLight: string;   // e.g. 'from-emerald-50 to-emerald-100'
  chartColor: string;      // HEX code for the custom SVG Charts e.g. '#059669'
  chartColorAlt: string;   // HEX code e.g. '#34d399'
}

export const colorThemes: Record<string, ThemeStyle> = {
  blue: {
    id: 'blue',
    name: 'Geométrico Azul (Padrão)',
    primary: 'bg-blue-600', // matches #3182CE style nicely in tailwind
    hover: 'hover:bg-blue-700',
    text: 'text-blue-700',
    border: 'border-blue-500',
    borderLight: 'border-blue-200',
    background: 'bg-[#EBF8FF]',
    badge: 'bg-[#EBF8FF] text-[#2B6CB0] border border-[#BEE3F8]',
    accent: 'bg-blue-600',
    focusRing: 'focus:ring-blue-500 focus:border-blue-500',
    focusRingOnly: 'focus:ring-blue-500',
    gradient: 'from-blue-600 to-blue-800',
    gradientLight: 'from-blue-50 to-blue-100/50',
    chartColor: '#3182CE',
    chartColorAlt: '#63B3ED'
  },
  slate: {
    id: 'slate',
    name: 'Grafite Moderno',
    primary: 'bg-slate-700',
    hover: 'hover:bg-slate-800',
    text: 'text-slate-700',
    border: 'border-slate-500',
    borderLight: 'border-slate-200',
    background: 'bg-slate-50',
    badge: 'bg-slate-100 text-slate-800',
    accent: 'bg-slate-700',
    focusRing: 'focus:ring-slate-500 focus:border-slate-500',
    focusRingOnly: 'focus:ring-slate-500',
    gradient: 'from-slate-700 to-slate-900',
    gradientLight: 'from-slate-50 to-slate-100/50',
    chartColor: '#475569',
    chartColorAlt: '#94a3b8'
  },
  indigo: {
    id: 'indigo',
    name: 'Azul Real',
    primary: 'bg-indigo-600',
    hover: 'hover:bg-indigo-700',
    text: 'text-indigo-600',
    border: 'border-indigo-500',
    borderLight: 'border-indigo-200',
    background: 'bg-indigo-50/50',
    badge: 'bg-indigo-100 text-indigo-800',
    accent: 'bg-indigo-600',
    focusRing: 'focus:ring-indigo-500 focus:border-indigo-500',
    focusRingOnly: 'focus:ring-indigo-500',
    gradient: 'from-indigo-600 to-indigo-800',
    gradientLight: 'from-indigo-50 to-indigo-100/50',
    chartColor: '#4f46e5',
    chartColorAlt: '#818cf8'
  },
  emerald: {
    id: 'emerald',
    name: 'Verde Esmeralda',
    primary: 'bg-emerald-600',
    hover: 'hover:bg-emerald-700',
    text: 'text-emerald-600',
    border: 'border-emerald-500',
    borderLight: 'border-emerald-200',
    background: 'bg-emerald-50/50',
    badge: 'bg-emerald-100 text-emerald-800 border border-emerald-200',
    accent: 'bg-emerald-600',
    focusRing: 'focus:ring-emerald-500 focus:border-emerald-500',
    focusRingOnly: 'focus:ring-emerald-500',
    gradient: 'from-emerald-600 to-emerald-800',
    gradientLight: 'from-emerald-100/30 to-emerald-50',
    chartColor: '#059669',
    chartColorAlt: '#34d399'
  },
  amber: {
    id: 'amber',
    name: 'Ouro Âmbar',
    primary: 'bg-amber-600',
    hover: 'hover:bg-amber-700',
    text: 'text-amber-600',
    border: 'border-amber-500',
    borderLight: 'border-amber-200',
    background: 'bg-amber-50/50',
    badge: 'bg-amber-100 text-amber-800',
    accent: 'bg-amber-600',
    focusRing: 'focus:ring-amber-500 focus:border-amber-500',
    focusRingOnly: 'focus:ring-amber-500',
    gradient: 'from-amber-600 to-amber-800',
    gradientLight: 'from-amber-50 to-amber-100/50',
    chartColor: '#d97706',
    chartColorAlt: '#fbbf24'
  },
  rose: {
    id: 'rose',
    name: 'Rosa Rubi',
    primary: 'bg-rose-600',
    hover: 'hover:bg-rose-700',
    text: 'text-rose-600',
    border: 'border-rose-500',
    borderLight: 'border-rose-200',
    background: 'bg-rose-50/50',
    badge: 'bg-rose-100 text-rose-800',
    accent: 'bg-rose-600',
    focusRing: 'focus:ring-rose-500 focus:border-rose-500',
    focusRingOnly: 'focus:ring-rose-500',
    gradient: 'from-rose-600 to-rose-800',
    gradientLight: 'from-rose-50 to-rose-100/50',
    chartColor: '#e11d48',
    chartColorAlt: '#fb7185'
  },
  violet: {
    id: 'violet',
    name: 'Púrpura Profunda',
    primary: 'bg-violet-600',
    hover: 'hover:bg-violet-700',
    text: 'text-violet-600',
    border: 'border-violet-500',
    borderLight: 'border-violet-200',
    background: 'bg-violet-50/50',
    badge: 'bg-violet-100 text-violet-800',
    accent: 'bg-violet-600',
    focusRing: 'focus:ring-violet-500 focus:border-violet-500',
    focusRingOnly: 'focus:ring-violet-500',
    gradient: 'from-violet-600 to-violet-800',
    gradientLight: 'from-violet-50 to-violet-100/50',
    chartColor: '#7c3aed',
    chartColorAlt: '#a78bfa'
  },
  sky: {
    id: 'sky',
    name: 'Azul Celeste',
    primary: 'bg-sky-600',
    hover: 'hover:bg-sky-700',
    text: 'text-sky-600',
    border: 'border-sky-500',
    borderLight: 'border-sky-200',
    background: 'bg-sky-50/50',
    badge: 'bg-sky-100 text-sky-800',
    accent: 'bg-sky-600',
    focusRing: 'focus:ring-sky-500 focus:border-sky-500',
    focusRingOnly: 'focus:ring-sky-500',
    gradient: 'from-sky-600 to-sky-800',
    gradientLight: 'from-sky-50 to-sky-100/50',
    chartColor: '#0284c7',
    chartColorAlt: '#38bdf8'
  }
};

export const currencySymbolsList = [
  { value: 'R$', label: 'Real (R$)' },
  { value: '$', label: 'Dólar ($)' },
  { value: '€', label: 'Euro (€)' },
  { value: '£', label: 'Libra (£)' },
  { value: '¥', label: 'Iene (¥)' },
  { value: 'US$', label: 'Dólar Am. (US$)' },
  { value: 'CHF', label: 'Franco Suíço (CHF)' },
  { value: 'COP', label: 'Peso Col. (COP)' },
  { value: 'MXN', label: 'Peso Mex. (MXN)' },
  { value: 'Custom', label: 'Outro (Customizado)' }
];
