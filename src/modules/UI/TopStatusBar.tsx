import React, { useState, useEffect } from 'react';
import { Wifi, Battery, Maximize, Minimize, Terminal as TermIcon, ShieldCheck, Compass, Glasses, Eye, EyeOff, QrCode, PlayCircle } from 'lucide-react';
import { WindowId } from '../../types';
import { gyroscopeSystem } from '../Sensors/GyroscopeSystem';
import { ubuntuRM3DoF, UbuntuRM3DoFState } from '../Sensors/UbuntuRM3DoF';

interface TopStatusBarProps {
  onOpenWindow: (id: WindowId) => void;
  onToggleMainMenu: () => void;
  splitScreenVR?: boolean;
  onToggleSplitScreen?: () => void;
  fisheyeEnabled?: boolean;
  onToggleFisheye?: () => void;
  onOpenCardboardScanner?: () => void;
  eye?: 'left' | 'right' | 'mono';
  onToggleDiagnostic?: () => void;
}

export const TopStatusBar: React.FC<TopStatusBarProps> = ({
  onOpenWindow,
  onToggleMainMenu,
  splitScreenVR = false,
  onToggleSplitScreen,
  fisheyeEnabled = false,
  onToggleFisheye,
  onOpenCardboardScanner,
  eye = 'mono',
  onToggleDiagnostic,
}) => {
  const [timeStr, setTimeStr] = useState('');
  const [dateStr, setDateStr] = useState('');
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [recenterNotice, setRecenterNotice] = useState(false);
  const [dofState, setDofState] = useState<UbuntuRM3DoFState>(() => ubuntuRM3DoF.getState());
  const [isActivating, setIsActivating] = useState(false);

  useEffect(() => {
    const unsub = ubuntuRM3DoF.subscribe((st) => {
      setDofState(st);
    });
    return () => unsub();
  }, []);

  useEffect(() => {
    const updateTime = () => {
      const now = new Date();
      setTimeStr(
        now.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })
      );
      setDateStr(
        now.toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: 'short' })
      );
    };

    updateTime();
    const timer = setInterval(updateTime, 1000);
    return () => clearInterval(timer);
  }, []);

  const handleActivate3DoF = async () => {
    setIsActivating(true);
    try {
      await ubuntuRM3DoF.activate();
      setRecenterNotice(true);
      setTimeout(() => setRecenterNotice(false), 1500);
    } finally {
      setIsActivating(false);
    }
  };

  const handleRecenterGyro = () => {
    gyroscopeSystem.recenter();
    setRecenterNotice(true);
    setTimeout(() => setRecenterNotice(false), 1200);
  };

  const toggleFullscreen = () => {
    if (!document.fullscreenElement) {
      document.documentElement.requestFullscreen().catch(() => {});
      setIsFullscreen(true);
    } else {
      document.exitFullscreen().catch(() => {});
      setIsFullscreen(false);
    }
  };

  const posMode = eye === 'mono' ? 'fixed' : 'absolute';

  return (
    <header
      id={eye === 'mono' || eye === 'left' ? 'ubunturm-top-statusbar' : `ubunturm-top-statusbar-${eye}`}
      className={`${posMode} top-0 left-0 right-0 h-8 sm:h-9 z-40 px-2 sm:px-3 bg-[#120f18]/75 backdrop-blur-md border-b border-white/10 text-white flex items-center justify-between text-xs select-none pointer-events-auto`}
    >
      {/* Left: Brand Identity + Fast App Menu Button */}
      <div className="flex items-center gap-2">
        <button
          onClick={onToggleMainMenu}
          className="flex items-center gap-1.5 px-2 py-0.5 rounded-lg bg-white/5 hover:bg-white/15 text-neutral-200 transition-colors cursor-pointer"
        >
          <span className="w-2 h-2 rounded-full bg-[#E95420]" />
          <span className="font-bold tracking-wider text-[11px]">UBUNTURM</span>
        </button>

        <span className="text-neutral-500 hidden sm:inline">•</span>

        <span className="hidden md:flex items-center gap-1 text-[11px] text-emerald-400 font-medium">
          <ShieldCheck className="w-3.5 h-3.5" />
          <span>Realidade Mista (Câmera Real)</span>
        </span>
      </div>

      {/* Center: Live Clock & Date */}
      <div className="flex items-center gap-2 text-center">
        <span className="text-[11px] text-neutral-300 font-mono font-medium">
          {dateStr} {timeStr}
        </span>
      </div>

      {/* Right: Quick MR Toggles and Android Status Icons */}
      <div className="flex items-center gap-1.5 sm:gap-2">
        {/* Split Screen VR (Google Cardboard) Button */}
        {onToggleSplitScreen && (
          <button
            onClick={onToggleSplitScreen}
            title={splitScreenVR ? 'Sair do Modo Dividir Tela VR' : 'Dividir Tela ao Meio (Modo VR Google Cardboard)'}
            className={`flex items-center gap-1 px-2 py-0.5 rounded-lg text-[10px] font-medium transition-all cursor-pointer ${
              splitScreenVR
                ? 'bg-cyan-500/30 text-cyan-200 border border-cyan-400 animate-pulse'
                : 'bg-white/5 hover:bg-white/15 text-neutral-300 border border-white/10'
            }`}
          >
            <Glasses className="w-3 h-3 text-cyan-400" />
            <span className="hidden md:inline">{splitScreenVR ? 'Tela Dividida (VR)' : 'Dividir Tela'}</span>
          </button>
        )}

        {/* Fisheye Lens Effect Toggle Button */}
        {onToggleFisheye && (
          <button
            onClick={onToggleFisheye}
            title={fisheyeEnabled ? 'Efeito Olho de Peixe: ATIVO (Clique para desativar)' : 'Efeito Olho de Peixe: DESATIVADO (Clique para ativar)'}
            className={`flex items-center gap-1 px-2 py-0.5 rounded-lg text-[10px] font-mono transition-all cursor-pointer ${
              fisheyeEnabled
                ? 'bg-amber-500/25 text-amber-200 border border-amber-400/40'
                : 'bg-white/5 hover:bg-white/15 text-neutral-400 border border-white/10'
            }`}
          >
            {fisheyeEnabled ? <Eye className="w-3 h-3 text-amber-400" /> : <EyeOff className="w-3 h-3 text-neutral-400" />}
            <span className="hidden lg:inline">{fisheyeEnabled ? 'Olho de Peixe' : 'Sem Olho de Peixe'}</span>
          </button>
        )}

        {/* Google Cardboard QR Code Scanner Button */}
        {onOpenCardboardScanner && (
          <button
            onClick={onOpenCardboardScanner}
            title="Escanear QR Code do Google Cardboard (Remove o efeito olho de peixe)"
            className="flex items-center gap-1 px-2 py-0.5 rounded-lg bg-gradient-to-r from-[#E95420]/30 to-[#77216F]/30 hover:brightness-125 border border-[#E95420]/40 text-neutral-200 text-[10px] font-medium transition-all cursor-pointer"
          >
            <QrCode className="w-3 h-3 text-[#E95420]" />
            <span className="hidden sm:inline">QR Cardboard</span>
          </button>
        )}

        {/* 3DoF Activation / Recenter Button */}
        {!dofState.enabled || dofState.permissionState === 'prompt' ? (
          <button
            onClick={handleActivate3DoF}
            disabled={isActivating || dofState.permissionState === 'unsupported'}
            title="Iniciar sensores de orientação 3DoF com permissão"
            className="flex items-center gap-1.5 px-2.5 py-0.5 rounded-lg text-[10px] font-bold font-mono bg-gradient-to-r from-cyan-600 to-emerald-600 hover:brightness-110 active:scale-95 text-white border border-cyan-400 shadow-md shadow-cyan-900/30 transition-all cursor-pointer animate-pulse"
          >
            <Compass className="w-3 h-3 text-white" />
            <span>{isActivating ? 'ATIVANDO...' : 'ATIVAR 3DoF'}</span>
          </button>
        ) : (
          <button
            onClick={handleRecenterGyro}
            title="3DoF Ativo (Clique para Recalibrar centro espacial 0/0/0)"
            className={`flex items-center gap-1 px-2 py-0.5 rounded-lg text-[10px] font-mono transition-all cursor-pointer ${
              recenterNotice
                ? 'bg-emerald-500/30 text-emerald-300 border border-emerald-400'
                : 'bg-white/5 hover:bg-white/15 text-cyan-300 border border-cyan-500/30'
            }`}
          >
            <Compass className={`w-3 h-3 ${recenterNotice ? 'rotate-180 transition-transform' : ''}`} />
            <span className="hidden sm:inline">{recenterNotice ? 'Recalibrado!' : '3DoF ATIVO'}</span>
          </button>
        )}

        {/* Toggle Diagnostic Panel Button */}
        {onToggleDiagnostic && (
          <button
            onClick={onToggleDiagnostic}
            title="Abrir/Fechar Painel de Diagnóstico 3DoF"
            className="p-1 rounded-lg bg-white/5 hover:bg-white/15 text-cyan-300 border border-white/10 text-[10px] cursor-pointer"
          >
            <span className="font-mono text-[9px] font-bold px-0.5">DEBUG</span>
          </button>
        )}

        {/* Quick Terminal Launcher */}
        <button
          onClick={() => onOpenWindow('terminal')}
          title="Abrir Terminal Bash MR"
          className="p-1 rounded-lg bg-white/5 hover:bg-white/15 text-neutral-300 cursor-pointer"
        >
          <TermIcon className="w-3.5 h-3.5 text-[#E95420]" />
        </button>

        {/* Fullscreen Toggle */}
        <button
          onClick={toggleFullscreen}
          title="Alternar Tela Cheia"
          className="p-1 rounded-lg bg-white/5 hover:bg-white/15 text-neutral-300 cursor-pointer"
        >
          {isFullscreen ? <Minimize className="w-3.5 h-3.5" /> : <Maximize className="w-3.5 h-3.5" />}
        </button>

        <div className="h-3 w-[1px] bg-white/15 mx-0.5" />

        {/* Android system icons */}
        <div className="flex items-center gap-1.5 text-neutral-400 text-[11px]">
          <Wifi className="w-3.5 h-3.5 text-neutral-300" />
          <div className="flex items-center gap-0.5 text-neutral-300">
            <span className="text-[10px] font-mono">98%</span>
            <Battery className="w-3.5 h-3.5 text-emerald-400" />
          </div>
        </div>
      </div>
    </header>
  );
};
