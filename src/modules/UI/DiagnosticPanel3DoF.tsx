import React, { useState, useEffect, useRef } from 'react';
import { ubuntuRM3DoF, UbuntuRM3DoFState } from '../Sensors/UbuntuRM3DoF';
import { gyroscopeSystem, DevicePose } from '../Sensors/GyroscopeSystem';
import { Compass, RotateCcw, ShieldCheck, AlertTriangle, ChevronDown, ChevronUp, GripHorizontal } from 'lucide-react';

interface DiagnosticPanel3DoFProps {
  onRecenterNotice?: () => void;
  isOpenDefault?: boolean;
}

export const DiagnosticPanel3DoF: React.FC<DiagnosticPanel3DoFProps> = ({
  onRecenterNotice,
  isOpenDefault = true,
}) => {
  const [dofState, setDofState] = useState<UbuntuRM3DoFState>(() => ubuntuRM3DoF.getState());
  const [pose6, setPose6] = useState<DevicePose>(() => gyroscopeSystem.getCurrentPose());
  useEffect(() => gyroscopeSystem.subscribe((_o, p) => setPose6({ ...p })), []);
  const [isMinimized, setIsMinimized] = useState<boolean>(!isOpenDefault);
  const [statusMessage, setStatusMessage] = useState<string>('');
  const [isActivating, setIsActivating] = useState<boolean>(false);

  // Position state (persisted or dynamic based on screen)
  const [pos, setPos] = useState<{ x: number; y: number } | null>(() => {
    try {
      const saved = localStorage.getItem('ubunturm_3dof_bar_pos');
      if (saved) {
        const parsed = JSON.parse(saved);
        if (typeof parsed.x === 'number' && typeof parsed.y === 'number') {
          return parsed;
        }
      }
    } catch {
      // ignore
    }
    return null;
  });

  const [isDragging, setIsDragging] = useState(false);
  const dragStartRef = useRef<{
    pointerId: number;
    startX: number;
    startY: number;
    initX: number;
    initY: number;
    hasMoved: boolean;
  } | null>(null);

  const panelRef = useRef<HTMLDivElement | null>(null);

  // Initialize default position on mount or resize if not set
  useEffect(() => {
    const initPos = () => {
      if (typeof window === 'undefined') return;
      const screenW = window.innerWidth;
      const screenH = window.innerHeight;
      const panelW = isMinimized ? 175 : Math.min(300, screenW - 32);
      const panelH = isMinimized ? 44 : 330;

      setPos((prev) => {
        if (!prev) {
          return {
            x: Math.max(12, screenW - panelW - 16),
            y: Math.max(45, screenH - panelH - 16),
          };
        }
        // Ensure clamped inside screen
        return {
          x: Math.max(8, Math.min(screenW - panelW - 8, prev.x)),
          y: Math.max(38, Math.min(screenH - panelH - 8, prev.y)),
        };
      });
    };

    if (!pos) {
      initPos();
    }

    window.addEventListener('resize', initPos);
    return () => window.removeEventListener('resize', initPos);
  }, [isMinimized]);

  useEffect(() => {
    const unsub = ubuntuRM3DoF.subscribe((st) => {
      setDofState(st);
    });
    return () => unsub();
  }, []);

  const handleActivate = async (e?: React.MouseEvent) => {
    if (e) e.stopPropagation();
    setIsActivating(true);
    setStatusMessage('Solicitando sensores...');
    try {
      const res = await ubuntuRM3DoF.activate();
      setStatusMessage(res.message);
      if (res.success && onRecenterNotice) {
        onRecenterNotice();
      }
    } catch (e: any) {
      setStatusMessage(e?.message || 'Falha na ativação');
    } finally {
      setIsActivating(false);
    }
  };

  const handleRecenter = (e?: React.MouseEvent) => {
    if (e) e.stopPropagation();
    ubuntuRM3DoF.recenter();
    setStatusMessage('Centro recalibrado para (0, 0, 0)');
    if (onRecenterNotice) onRecenterNotice();
    setTimeout(() => setStatusMessage(''), 2000);
  };

  // Pointer drag start
  const handlePointerDown = (e: React.PointerEvent) => {
    // If clicking a button or range inside the panel, don't initiate drag
    const target = e.target as HTMLElement;
    if (target.closest('button') && !target.closest('[data-drag-handle]')) {
      return;
    }

    const currentX = pos ? pos.x : 0;
    const currentY = pos ? pos.y : 0;

    dragStartRef.current = {
      pointerId: e.pointerId,
      startX: e.clientX,
      startY: e.clientY,
      initX: currentX,
      initY: currentY,
      hasMoved: false,
    };

    setIsDragging(true);
    try {
      (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    } catch {
      // ignore
    }
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    if (!dragStartRef.current || !isDragging) return;

    const dx = e.clientX - dragStartRef.current.startX;
    const dy = e.clientY - dragStartRef.current.startY;

    if (Math.abs(dx) > 3 || Math.abs(dy) > 3) {
      dragStartRef.current.hasMoved = true;
    }

    const screenW = window.innerWidth;
    const screenH = window.innerHeight;
    const panelW = panelRef.current ? panelRef.current.offsetWidth : (isMinimized ? 175 : 290);
    const panelH = panelRef.current ? panelRef.current.offsetHeight : (isMinimized ? 44 : 330);

    const newX = Math.max(8, Math.min(screenW - panelW - 8, dragStartRef.current.initX + dx));
    const newY = Math.max(38, Math.min(screenH - panelH - 8, dragStartRef.current.initY + dy));

    setPos({ x: newX, y: newY });
  };

  const handlePointerUp = (e: React.PointerEvent) => {
    if (dragStartRef.current) {
      try {
        (e.currentTarget as HTMLElement).releasePointerCapture(dragStartRef.current.pointerId);
      } catch {
        // ignore
      }

      // If user dragged, save position
      if (dragStartRef.current.hasMoved && pos) {
        try {
          localStorage.setItem('ubunturm_3dof_bar_pos', JSON.stringify(pos));
        } catch {
          // ignore
        }
      }
    }

    dragStartRef.current = null;
    setIsDragging(false);
  };

  const handleToggleMinimize = (e: React.MouseEvent) => {
    e.stopPropagation();
    // Only toggle if user didn't drag
    if (dragStartRef.current?.hasMoved) return;
    setIsMinimized((prev) => !prev);
  };

  // Inline positioning
  const stylePos: React.CSSProperties = pos
    ? {
        position: 'fixed',
        left: `${pos.x}px`,
        top: `${pos.y}px`,
        touchAction: 'none',
      }
    : {
        position: 'fixed',
        right: '16px',
        bottom: '16px',
        touchAction: 'none',
      };

  return (
    <div
      ref={panelRef}
      id="ubunturm-3dof-diagnostic-panel"
      style={stylePos}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerUp}
      className={`z-50 font-mono text-[11px] select-none pointer-events-auto transition-shadow ${
        isDragging ? 'cursor-grabbing scale-[1.01] shadow-2xl opacity-95' : 'cursor-grab'
      }`}
    >
      {/* Minimized Barra do 3DoF (Pill Bar) */}
      {isMinimized ? (
        <div
          data-drag-handle="true"
          className="flex items-center gap-2 px-3 py-2 rounded-full bg-black/85 backdrop-blur-md border border-cyan-500/40 text-cyan-200 shadow-2xl hover:bg-black/95 transition-all group"
          title="Arraste para mover • Clique para expandir"
        >
          <GripHorizontal className="w-3.5 h-3.5 text-cyan-400/60 group-hover:text-cyan-300 shrink-0" />
          <span
            className={`w-2 h-2 rounded-full shrink-0 ${
              dofState.enabled ? 'bg-emerald-400 animate-pulse' : 'bg-amber-400'
            }`}
          />
          <span className="font-bold text-[10px] whitespace-nowrap">
            3DoF: {dofState.enabled ? 'ON' : 'OFF'}
          </span>
          <button
            onClick={handleToggleMinimize}
            className="p-1 rounded-full hover:bg-white/15 text-neutral-300 hover:text-white transition-colors cursor-pointer"
            title="Expandir painel de diagnóstico"
          >
            <ChevronUp className="w-3.5 h-3.5" />
          </button>
        </div>
      ) : (
        /* Full Diagnostic Window */
        <div className="w-[280px] sm:w-[300px] rounded-xl bg-[#120f18]/95 backdrop-blur-lg border border-cyan-500/30 text-white shadow-2xl overflow-hidden flex flex-col">
          {/* Header - Drag Handle */}
          <div
            data-drag-handle="true"
            className="flex items-center justify-between px-3 py-2 bg-white/5 border-b border-white/10 cursor-grab active:cursor-grabbing"
            title="Arraste para mover o painel do 3DoF"
          >
            <div className="flex items-center gap-1.5 text-cyan-300 font-semibold text-xs">
              <GripHorizontal className="w-4 h-4 text-cyan-400/60" />
              <Compass className="w-3.5 h-3.5 text-cyan-400" />
              <span>Painel 3DoF</span>
            </div>
            <button
              onClick={handleToggleMinimize}
              className="text-neutral-400 hover:text-white p-1 rounded hover:bg-white/10 transition-colors cursor-pointer"
              title="Minimizar para barra"
            >
              <ChevronDown className="w-4 h-4" />
            </button>
          </div>

          <div className="p-3 space-y-2.5">
            {/* Fallback Warning if unsupported */}
            {dofState.permissionState === 'unsupported' && (
              <div className="p-2 rounded-lg bg-red-950/50 border border-red-500/30 text-red-200 text-[10px] flex items-center gap-2">
                <AlertTriangle className="w-4 h-4 text-red-400 shrink-0" />
                <span>Sensor de orientação não disponível</span>
              </div>
            )}

            {/* Core Status Summary */}
            <div className="grid grid-cols-2 gap-1.5 text-[10px]">
              <div className="p-1.5 rounded bg-white/5 border border-white/5">
                <span className="text-neutral-400 block text-[9px]">3DoF STATUS</span>
                <span className={`font-bold ${dofState.enabled ? 'text-emerald-400' : 'text-amber-400'}`}>
                  {dofState.enabled ? 'ON' : 'OFF'}
                </span>
              </div>
              <div className="p-1.5 rounded bg-white/5 border border-white/5">
                <span className="text-neutral-400 block text-[9px]">PERMISSION</span>
                <span
                  className={`font-bold ${
                    dofState.permissionState === 'granted'
                      ? 'text-emerald-400'
                      : dofState.permissionState === 'denied'
                      ? 'text-red-400'
                      : dofState.permissionState === 'unsupported'
                      ? 'text-neutral-400'
                      : 'text-amber-300'
                  }`}
                >
                  {dofState.permissionState}
                </span>
              </div>
              <div className="p-1.5 rounded bg-white/5 border border-white/5 col-span-2 flex items-center justify-between">
                <div>
                  <span className="text-neutral-400 block text-[9px]">SENSOR HARDWARE</span>
                  <span className={`font-bold ${dofState.isReceiving ? 'text-emerald-400' : 'text-neutral-400'}`}>
                    {dofState.isReceiving ? 'RECEIVING' : 'NOT RECEIVING'}
                  </span>
                </div>
                <span
                  className={`w-2.5 h-2.5 rounded-full ${
                    dofState.isReceiving ? 'bg-emerald-400 animate-pulse' : 'bg-neutral-600'
                  }`}
                />
              </div>
            </div>

            {/* Raw Sensors (Alpha / Beta / Gamma) */}
            <div className="p-2 rounded-lg bg-black/40 border border-white/5 space-y-1">
              <span className="text-[9px] text-neutral-400 block font-semibold">SENSOR RAW (GRAUS)</span>
              <div className="grid grid-cols-3 gap-1 text-[10px]">
                <div>
                  <span className="text-neutral-500 block text-[8px]">ALPHA</span>
                  <span className="text-neutral-200">{dofState.rawAlpha.toFixed(1)}°</span>
                </div>
                <div>
                  <span className="text-neutral-500 block text-[8px]">BETA</span>
                  <span className="text-neutral-200">{dofState.rawBeta.toFixed(1)}°</span>
                </div>
                <div>
                  <span className="text-neutral-500 block text-[8px]">GAMMA</span>
                  <span className="text-neutral-200">{dofState.rawGamma.toFixed(1)}°</span>
                </div>
              </div>
            </div>

            {/* Computed Head Orientation (Yaw / Pitch / Roll) */}
            <div className="p-2 rounded-lg bg-cyan-950/30 border border-cyan-500/20 space-y-1">
              <span className="text-[9px] text-cyan-300 block font-semibold">HEAD POSE (3DoF WORLD)</span>
              <div className="grid grid-cols-3 gap-1 text-[10px]">
                <div>
                  <span className="text-cyan-400/70 block text-[8px]">YAW</span>
                  <span className="text-cyan-200 font-bold">{dofState.yaw.toFixed(1)}°</span>
                </div>
                <div>
                  <span className="text-emerald-400/70 block text-[8px]">PITCH</span>
                  <span className="text-emerald-200 font-bold">{dofState.pitch.toFixed(1)}°</span>
                </div>
                <div>
                  <span className="text-amber-400/70 block text-[8px]">ROLL</span>
                  <span className="text-amber-200 font-bold">{dofState.roll.toFixed(1)}°</span>
                </div>
              </div>
            </div>

            {/* Posição 6DoF (Gabi6DOF) */}
            <div className="p-2 rounded-lg bg-purple-950/30 border border-purple-500/20 space-y-1">
              <span className="text-[9px] text-purple-300 block font-semibold">
                POSIÇÃO ({pose6.motionMode === '6dof' ? '6DoF ATIVO' : '6DoF aguardando movimento do sensor'})
              </span>
              <div className="grid grid-cols-3 gap-1 text-[10px]">
                <div>
                  <span className="text-purple-400/70 block text-[8px]">X (cm)</span>
                  <span className="text-purple-200 font-bold">{(pose6.posX * 100).toFixed(0)}</span>
                </div>
                <div>
                  <span className="text-purple-400/70 block text-[8px]">Y (cm)</span>
                  <span className="text-purple-200 font-bold">{(pose6.posY * 100).toFixed(0)}</span>
                </div>
                <div>
                  <span className="text-purple-400/70 block text-[8px]">Z (cm)</span>
                  <span className="text-purple-200 font-bold">{(pose6.posZ * 100).toFixed(0)}</span>
                </div>
              </div>
            </div>

            {/* Primary Action Buttons */}
            <div className="flex flex-col gap-1.5 pt-1">
              {!dofState.enabled || dofState.permissionState === 'prompt' ? (
                <button
                  onClick={handleActivate}
                  disabled={isActivating || dofState.permissionState === 'unsupported'}
                  className="w-full py-2 px-3 rounded-lg bg-gradient-to-r from-cyan-600 to-emerald-600 hover:brightness-110 active:scale-95 text-white font-bold text-xs tracking-wider flex items-center justify-center gap-1.5 shadow-lg shadow-cyan-900/40 cursor-pointer disabled:opacity-50 transition-all"
                >
                  <ShieldCheck className="w-4 h-4" />
                  <span>{isActivating ? 'SOLICITANDO...' : 'ATIVAR 3DoF'}</span>
                </button>
              ) : (
                <div className="flex gap-1.5">
                  <button
                    onClick={handleRecenter}
                    className="flex-1 py-1.5 px-2 rounded-lg bg-cyan-500/20 hover:bg-cyan-500/30 border border-cyan-500/40 text-cyan-200 text-[10px] font-semibold flex items-center justify-center gap-1 cursor-pointer transition-colors"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                    <span>RECENTER (0/0/0)</span>
                  </button>
                  <button
                    onClick={() => ubuntuRM3DoF.setEnabled(!dofState.enabled)}
                    className="py-1.5 px-2 rounded-lg bg-white/5 hover:bg-white/15 border border-white/10 text-neutral-300 text-[10px] cursor-pointer"
                  >
                    {dofState.enabled ? 'Pausar' : 'Retomar'}
                  </button>
                </div>
              )}
            </div>

            {/* Status Feedback Message */}
            {statusMessage && (
              <div className="text-[9px] text-cyan-300 text-center py-0.5 truncate">
                {statusMessage}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
