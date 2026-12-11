import React from 'react';
import { Sparkles, Camera, Hand, Layers, Cpu, Compass, Play, FileText, Settings, Terminal as TermIcon } from 'lucide-react';
import { WindowId } from '../../../types';

interface HomeContentProps {
  onOpenWindow: (id: WindowId) => void;
  onToggleCameraFacing: () => void;
  cameraFacing: 'environment' | 'user';
}

export const HomeContent: React.FC<HomeContentProps> = ({
  onOpenWindow,
  onToggleCameraFacing,
  cameraFacing,
}) => {
  return (
    <div className="p-5 h-full overflow-y-auto space-y-5 text-white">
      {/* Brand Header */}
      <div className="flex items-center justify-between pb-4 border-b border-white/10">
        <div>
          <h2 className="text-xl font-bold tracking-tight text-white flex items-center gap-2">
            <span>UbuntuRM</span>
            <span className="text-xs px-2 py-0.5 rounded-full bg-[#E95420]/20 text-[#E95420] border border-[#E95420]/40 font-mono">
              v1.0 MR
            </span>
          </h2>
          <p className="text-xs text-neutral-300">
            Realidade mista com a liberdade do Linux sobre a câmera real do Android.
          </p>
        </div>

        <button
          onClick={onToggleCameraFacing}
          className="px-3 py-1.5 rounded-xl bg-white/10 hover:bg-white/15 border border-white/15 text-xs text-neutral-200 flex items-center gap-2 cursor-pointer transition-colors"
        >
          <Camera className="w-3.5 h-3.5 text-[#E95420]" />
          <span>Câmera {cameraFacing === 'environment' ? 'Traseira' : 'Frontal'}</span>
        </button>
      </div>

      {/* System Status Grid */}
      <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
        <div className="p-3 rounded-xl bg-black/40 border border-white/10 flex flex-col gap-1">
          <div className="flex items-center justify-between text-xs text-neutral-400">
            <span>Sensor Óptico</span>
            <Camera className="w-3.5 h-3.5 text-emerald-400" />
          </div>
          <span className="text-sm font-semibold text-emerald-400">Câmera Real Ativa</span>
          <span className="text-[10px] text-neutral-400">Passthrough Baixa Latência</span>
        </div>

        <div className="p-3 rounded-xl bg-black/40 border border-white/10 flex flex-col gap-1">
          <div className="flex items-center justify-between text-xs text-neutral-400">
            <span>Hand Tracking</span>
            <Hand className="w-3.5 h-3.5 text-[#E95420]" />
          </div>
          <span className="text-sm font-semibold text-amber-300">Arquitetura Pronta</span>
          <span className="text-[10px] text-neutral-400">21 Pontos de Referência</span>
        </div>

        <div className="p-3 rounded-xl bg-black/40 border border-white/10 flex flex-col gap-1 col-span-2 sm:col-span-1">
          <div className="flex items-center justify-between text-xs text-neutral-400">
            <span>Ambiente</span>
            <Layers className="w-3.5 h-3.5 text-cyan-400" />
          </div>
          <span className="text-sm font-semibold text-cyan-300">Vidro Translúcido</span>
          <span className="text-[10px] text-neutral-400">Sobreposição Leve</span>
        </div>
      </div>

      {/* Quick Launch Cards */}
      <div>
        <h3 className="text-xs uppercase tracking-wider text-neutral-400 font-semibold mb-3">
          Acesso Rápido
        </h3>
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
          <button
            onClick={() => onOpenWindow('terminal')}
            className="p-3 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02] group"
          >
            <div className="w-10 h-10 rounded-xl bg-[#E95420]/20 flex items-center justify-center text-[#E95420] group-hover:bg-[#E95420] group-hover:text-white transition-colors">
              <TermIcon className="w-5 h-5" />
            </div>
            <span className="text-xs font-medium text-neutral-200">Terminal MR</span>
          </button>

          <button
            onClick={() => onOpenWindow('games')}
            className="p-3 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02] group"
          >
            <div className="w-10 h-10 rounded-xl bg-purple-500/20 flex items-center justify-center text-purple-400 group-hover:bg-purple-500 group-hover:text-white transition-colors">
              <Play className="w-5 h-5" />
            </div>
            <span className="text-xs font-medium text-neutral-200">Jogos MR</span>
          </button>

          <button
            onClick={() => onOpenWindow('files')}
            className="p-3 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02] group"
          >
            <div className="w-10 h-10 rounded-xl bg-blue-500/20 flex items-center justify-center text-blue-400 group-hover:bg-blue-500 group-hover:text-white transition-colors">
              <FileText className="w-5 h-5" />
            </div>
            <span className="text-xs font-medium text-neutral-200">Arquivos</span>
          </button>

          <button
            onClick={() => onOpenWindow('settings')}
            className="p-3 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col items-center text-center gap-2 cursor-pointer transition-all hover:scale-[1.02] group"
          >
            <div className="w-10 h-10 rounded-xl bg-neutral-500/20 flex items-center justify-center text-neutral-300 group-hover:bg-neutral-500 group-hover:text-white transition-colors">
              <Settings className="w-5 h-5" />
            </div>
            <span className="text-xs font-medium text-neutral-200">Configurações</span>
          </button>
        </div>
      </div>

      {/* Concept Clarification Box */}
      <div className="p-3.5 rounded-xl bg-gradient-to-r from-[#77216F]/20 to-[#E95420]/20 border border-white/10 text-xs text-neutral-300 leading-relaxed">
        <p className="font-semibold text-white mb-1">Princípio de Funcionamento:</p>
        O UbuntuRM não projeta um mundo virtual sintético. Ele utiliza a câmera física do aparelho como mundo real de fundo, e projeta as janelas do sistema operacional como hologramas translúcidos no seu campo de visão.
      </div>
    </div>
  );
};
