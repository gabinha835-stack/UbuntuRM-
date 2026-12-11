import React, { useState } from 'react';
import { Terminal as TermIcon, Calculator, Activity, Camera, FileEdit, Clock, Compass, Check } from 'lucide-react';
import { WindowId } from '../../../types';

interface AppsContentProps {
  onOpenWindow: (id: WindowId) => void;
}

export const AppsContent: React.FC<AppsContentProps> = ({ onOpenWindow }) => {
  const [activeTab, setActiveTab] = useState<'all' | 'calc' | 'monitor'>('all');
  const [calcDisplay, setCalcDisplay] = useState('0');
  const [calcMemory, setCalcMemory] = useState<number | null>(null);
  const [calcOp, setCalcOp] = useState<string | null>(null);

  const handleCalcNumber = (num: string) => {
    setCalcDisplay((prev) => (prev === '0' ? num : prev + num));
  };

  const handleCalcOp = (op: string) => {
    setCalcMemory(parseFloat(calcDisplay));
    setCalcOp(op);
    setCalcDisplay('0');
  };

  const handleCalcEquals = () => {
    if (calcMemory !== null && calcOp) {
      const current = parseFloat(calcDisplay);
      let res = 0;
      if (calcOp === '+') res = calcMemory + current;
      if (calcOp === '-') res = calcMemory - current;
      if (calcOp === '×') res = calcMemory * current;
      if (calcOp === '÷') res = current !== 0 ? calcMemory / current : 0;
      setCalcDisplay(res.toString());
      setCalcMemory(null);
      setCalcOp(null);
    }
  };

  const handleCalcClear = () => {
    setCalcDisplay('0');
    setCalcMemory(null);
    setCalcOp(null);
  };

  return (
    <div className="p-4 h-full flex flex-col text-white overflow-hidden">
      {/* Tab Filter */}
      <div className="flex items-center gap-2 pb-3 border-b border-white/10 shrink-0">
        <button
          onClick={() => setActiveTab('all')}
          className={`px-3 py-1 rounded-lg text-xs font-medium transition-colors ${
            activeTab === 'all'
              ? 'bg-[#E95420] text-white shadow-md shadow-[#E95420]/30'
              : 'bg-white/5 hover:bg-white/10 text-neutral-300'
          }`}
        >
          Todos os Apps
        </button>
        <button
          onClick={() => setActiveTab('calc')}
          className={`px-3 py-1 rounded-lg text-xs font-medium transition-colors ${
            activeTab === 'calc'
              ? 'bg-[#E95420] text-white shadow-md shadow-[#E95420]/30'
              : 'bg-white/5 hover:bg-white/10 text-neutral-300'
          }`}
        >
          Calculadora MR
        </button>
        <button
          onClick={() => setActiveTab('monitor')}
          className={`px-3 py-1 rounded-lg text-xs font-medium transition-colors ${
            activeTab === 'monitor'
              ? 'bg-[#E95420] text-white shadow-md shadow-[#E95420]/30'
              : 'bg-white/5 hover:bg-white/10 text-neutral-300'
          }`}
        >
          Monitor de Sistema
        </button>
      </div>

      {/* Tab Content */}
      <div className="flex-1 overflow-y-auto pt-4">
        {activeTab === 'all' && (
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
            <div
              onClick={() => onOpenWindow('terminal')}
              className="p-3.5 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02]"
            >
              <div className="w-10 h-10 rounded-xl bg-[#E95420]/20 text-[#E95420] flex items-center justify-center">
                <TermIcon className="w-5 h-5" />
              </div>
              <div>
                <p className="text-xs font-semibold text-white">Terminal Bash</p>
                <p className="text-[10px] text-neutral-400">Linha de comando Linux</p>
              </div>
            </div>

            <div
              onClick={() => setActiveTab('calc')}
              className="p-3.5 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02]"
            >
              <div className="w-10 h-10 rounded-xl bg-amber-500/20 text-amber-400 flex items-center justify-center">
                <Calculator className="w-5 h-5" />
              </div>
              <div>
                <p className="text-xs font-semibold text-white">Calculadora MR</p>
                <p className="text-[10px] text-neutral-400">Teclado numérico holográfico</p>
              </div>
            </div>

            <div
              onClick={() => setActiveTab('monitor')}
              className="p-3.5 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02]"
            >
              <div className="w-10 h-10 rounded-xl bg-emerald-500/20 text-emerald-400 flex items-center justify-center">
                <Activity className="w-5 h-5" />
              </div>
              <div>
                <p className="text-xs font-semibold text-white">Monitor de Recursos</p>
                <p className="text-[10px] text-neutral-400">Uso de CPU e Latência</p>
              </div>
            </div>

            <div
              onClick={() => onOpenWindow('files')}
              className="p-3.5 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02]"
            >
              <div className="w-10 h-10 rounded-xl bg-blue-500/20 text-blue-400 flex items-center justify-center">
                <FileEdit className="w-5 h-5" />
              </div>
              <div>
                <p className="text-xs font-semibold text-white">Nautilus Arquivos</p>
                <p className="text-[10px] text-neutral-400">Armazenamento do usuário</p>
              </div>
            </div>

            <div
              onClick={() => onOpenWindow('games')}
              className="p-3.5 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02]"
            >
              <div className="w-10 h-10 rounded-xl bg-purple-500/20 text-purple-400 flex items-center justify-center">
                <Compass className="w-5 h-5" />
              </div>
              <div>
                <p className="text-xs font-semibold text-white">Jogos MR</p>
                <p className="text-[10px] text-neutral-400">Alvos sobre o mundo real</p>
              </div>
            </div>

            <div
              onClick={() => onOpenWindow('settings')}
              className="p-3.5 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02]"
            >
              <div className="w-10 h-10 rounded-xl bg-rose-500/20 text-rose-400 flex items-center justify-center">
                <Camera className="w-5 h-5" />
              </div>
              <div>
                <p className="text-xs font-semibold text-white">Calibração MR</p>
                <p className="text-[10px] text-neutral-400">Ajuste fino de câmera e gestos</p>
              </div>
            </div>
          </div>
        )}

        {activeTab === 'calc' && (
          <div className="max-w-xs mx-auto p-4 rounded-xl bg-black/40 border border-white/10">
            <div className="p-3 mb-3 rounded-lg bg-black/60 border border-white/15 text-right font-mono text-xl text-emerald-400 overflow-x-auto">
              {calcDisplay}
            </div>

            <div className="grid grid-cols-4 gap-2 text-xs font-semibold">
              <button onClick={handleCalcClear} className="p-2.5 rounded-lg bg-red-500/20 text-red-300 hover:bg-red-500/30">C</button>
              <button onClick={() => handleCalcOp('÷')} className="p-2.5 rounded-lg bg-[#E95420]/30 text-[#E95420] hover:bg-[#E95420]/40">÷</button>
              <button onClick={() => handleCalcOp('×')} className="p-2.5 rounded-lg bg-[#E95420]/30 text-[#E95420] hover:bg-[#E95420]/40">×</button>
              <button onClick={() => handleCalcOp('-')} className="p-2.5 rounded-lg bg-[#E95420]/30 text-[#E95420] hover:bg-[#E95420]/40">-</button>

              {['7', '8', '9'].map((n) => (
                <button key={n} onClick={() => handleCalcNumber(n)} className="p-2.5 rounded-lg bg-white/5 hover:bg-white/15 text-white">{n}</button>
              ))}
              <button onClick={() => handleCalcOp('+')} className="p-2.5 rounded-lg bg-[#E95420]/30 text-[#E95420] hover:bg-[#E95420]/40 row-span-2 flex items-center justify-center">+</button>

              {['4', '5', '6'].map((n) => (
                <button key={n} onClick={() => handleCalcNumber(n)} className="p-2.5 rounded-lg bg-white/5 hover:bg-white/15 text-white">{n}</button>
              ))}

              {['1', '2', '3'].map((n) => (
                <button key={n} onClick={() => handleCalcNumber(n)} className="p-2.5 rounded-lg bg-white/5 hover:bg-white/15 text-white">{n}</button>
              ))}
              <button onClick={handleCalcEquals} className="p-2.5 rounded-lg bg-[#E95420] text-white hover:brightness-110 col-span-1">=</button>

              <button onClick={() => handleCalcNumber('0')} className="p-2.5 rounded-lg bg-white/5 hover:bg-white/15 text-white col-span-2">0</button>
              <button onClick={() => handleCalcNumber('.')} className="p-2.5 rounded-lg bg-white/5 hover:bg-white/15 text-white">.</button>
            </div>
          </div>
        )}

        {activeTab === 'monitor' && (
          <div className="space-y-3">
            <div className="p-3 rounded-xl bg-black/40 border border-white/10 space-y-2">
              <div className="flex justify-between text-xs">
                <span className="text-neutral-300">Processamento MR (VPU/GPU)</span>
                <span className="text-emerald-400 font-mono">18%</span>
              </div>
              <div className="w-full bg-white/10 h-2 rounded-full overflow-hidden">
                <div className="bg-emerald-400 h-full w-[18%]" />
              </div>
            </div>

            <div className="p-3 rounded-xl bg-black/40 border border-white/10 space-y-2">
              <div className="flex justify-between text-xs">
                <span className="text-neutral-300">Memória RAM Alocada</span>
                <span className="text-cyan-400 font-mono">420 MB / 6 GB</span>
              </div>
              <div className="w-full bg-white/10 h-2 rounded-full overflow-hidden">
                <div className="bg-cyan-400 h-full w-[24%]" />
              </div>
            </div>

            <div className="p-3 rounded-xl bg-black/40 border border-white/10 space-y-2">
              <div className="flex justify-between text-xs">
                <span className="text-neutral-300">Buffer do Stream de Câmera</span>
                <span className="text-amber-400 font-mono">12 ms (Estável)</span>
              </div>
              <div className="w-full bg-white/10 h-2 rounded-full overflow-hidden">
                <div className="bg-amber-400 h-full w-[12%]" />
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
