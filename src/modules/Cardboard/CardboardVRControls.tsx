import React from 'react';
import {
  Glasses,
  QrCode,
  Eye,
  EyeOff,
  Minimize2,
  Sliders,
  CheckCircle2,
  Sparkles,
  Split,
  RefreshCw,
} from 'lucide-react';
import { CardboardProfile } from './CardboardSystem';

interface CardboardVRControlsProps {
  splitScreenVR: boolean;
  splitScreenMode: 'halves' | 'stereoscopic';
  fisheyeEnabled: boolean;
  fisheyeIntensity: number;
  onToggleSplitScreen: () => void;
  onToggleSplitMode: () => void;
  onToggleFisheye: () => void;
  onOpenScanner: () => void;
  cardboardProfile: CardboardProfile | null;
}

export const CardboardVRControls: React.FC<CardboardVRControlsProps> = ({
  splitScreenVR,
  splitScreenMode,
  fisheyeEnabled,
  fisheyeIntensity,
  onToggleSplitScreen,
  onToggleSplitMode,
  onToggleFisheye,
  onOpenScanner,
  cardboardProfile,
}) => {
  if (!splitScreenVR) return null;

  return (
    <>
      {/* Physical Alignment Markings for Cardboard Headset (Vertical center line and top/bottom notches) */}
      <div className="fixed inset-y-0 left-1/2 -translate-x-1/2 w-0.5 pointer-events-none z-40 flex flex-col justify-between items-center">
        {/* Top Alignment Notch */}
        <div className="w-1.5 h-6 bg-white/70 rounded-b shadow-[0_0_8px_rgba(255,255,255,0.8)]" />
        {/* Center dot marker */}
        <div className="w-1 h-1 bg-white/40 rounded-full" />
        {/* Bottom Alignment Notch */}
        <div className="w-1.5 h-6 bg-white/70 rounded-t shadow-[0_0_8px_rgba(255,255,255,0.8)]" />
      </div>

      {/* Floating Cardboard HUD Controls */}
      <div className="fixed top-8 left-1/2 -translate-x-1/2 z-40 pointer-events-auto flex items-center gap-1.5 p-1.5 rounded-full bg-[#16121f]/90 backdrop-blur-md border border-white/20 shadow-2xl text-white text-xs select-none">
        {/* Headset Profile or Default Badge */}
        <div className="flex items-center gap-1.5 pl-2.5 pr-2 py-1 rounded-full bg-white/5 border border-white/10 text-[11px]">
          <Glasses className="w-3.5 h-3.5 text-[#E95420]" />
          <span className="font-semibold text-neutral-200">
            {cardboardProfile ? cardboardProfile.model : 'Google Cardboard VR'}
          </span>
          {cardboardProfile && (
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" title="Perfil Óptico Ativo" />
          )}
        </div>

        {/* Toggle Split Mode: Metades da Câmera vs Estereoscópico */}
        <button
          onClick={onToggleSplitMode}
          title="Alternar entre Metades da Câmera (uma parte de cada lado) e Estereoscópico"
          className="flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-white/10 hover:bg-white/20 text-neutral-200 hover:text-white transition-colors cursor-pointer text-[11px]"
        >
          <Split className="w-3 h-3 text-cyan-400" />
          <span>
            {splitScreenMode === 'halves' ? 'Câmera: Metades (E/D)' : 'Câmera: Estereoscópica'}
          </span>
        </button>

        {/* Fisheye status & toggle */}
        <button
          onClick={onToggleFisheye}
          title={fisheyeEnabled ? 'Clique para desativar o efeito olho de peixe' : 'Clique para ativar o efeito olho de peixe'}
          className={`flex items-center gap-1.5 px-2.5 py-1 rounded-full transition-colors cursor-pointer text-[11px] border ${
            fisheyeEnabled
              ? 'bg-amber-500/20 border-amber-500/40 text-amber-200 hover:bg-amber-500/30'
              : 'bg-emerald-500/20 border-emerald-500/40 text-emerald-200 hover:bg-emerald-500/30'
          }`}
        >
          {fisheyeEnabled ? (
            <>
              <Eye className="w-3 h-3 text-amber-400" />
              <span>Olho de Peixe: ATIVO</span>
            </>
          ) : (
            <>
              <EyeOff className="w-3 h-3 text-emerald-400" />
              <span>Olho de Peixe: REMOVIDO</span>
            </>
          )}
        </button>

        {/* QR Scanner trigger */}
        <button
          onClick={onOpenScanner}
          className="flex items-center gap-1.5 px-3 py-1 rounded-full bg-gradient-to-r from-[#E95420] to-[#77216F] hover:brightness-110 active:scale-95 text-white font-medium transition-all shadow-md cursor-pointer text-[11px]"
        >
          <QrCode className="w-3 h-3" />
          <span>Escanear QR Cardboard</span>
        </button>

        {/* Exit Split-Screen */}
        <button
          onClick={onToggleSplitScreen}
          title="Sair da tela dividida (Voltar para tela única)"
          className="p-1.5 rounded-full hover:bg-white/15 text-neutral-400 hover:text-white transition-colors cursor-pointer"
        >
          <Minimize2 className="w-3.5 h-3.5" />
        </button>
      </div>
    </>
  );
};
