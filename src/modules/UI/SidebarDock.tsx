import React, { useRef, useState } from 'react';
import { Home, Smartphone, AppWindow, Folder, Gamepad2, Settings, Compass, Sparkles, Camera, Terminal, GripHorizontal, Pin, Crosshair } from 'lucide-react';
import { WindowId, WindowState } from '../../types';
import { SpatialProjection, gyroscopeSystem } from '../Sensors/GyroscopeSystem';

interface SidebarDockProps {
  onOpenWindow: (id: WindowId) => void;
  onToggleMainMenu: () => void;
  isMainMenuOpen: boolean;
  windows: WindowState[];
  onToggleCameraFacing: () => void;
  cameraFacing: 'environment' | 'user';
  dockPosition: { x: number; y: number };
  onMoveDock: (newPos: { x: number; y: number }) => void;
  onDockDragEnd?: () => void;
  spatialProjection?: SpatialProjection;
  isAnchored?: boolean;
  trackingMode?: '3dof' | '6dof' | 'head_locked';
  onToggleDockAnchor?: () => void;
  onRecenterDock?: () => void;
  isPinchGrabbed?: boolean;
  pinchHoveredButtonId?: string | null;
  eye?: 'left' | 'right' | 'mono';
}

export const SidebarDock: React.FC<SidebarDockProps> = ({
  onOpenWindow,
  onToggleMainMenu,
  isMainMenuOpen,
  windows,
  onToggleCameraFacing,
  cameraFacing,
  dockPosition,
  onMoveDock,
  onDockDragEnd,
  spatialProjection,
  isAnchored = true,
  trackingMode = '3dof',
  onToggleDockAnchor,
  onRecenterDock,
  isPinchGrabbed = false,
  pinchHoveredButtonId = null,
  eye = 'mono',
}) => {
  const [isDragging, setIsDragging] = useState(false);
  const dragStartRef = useRef<{ startX: number; startY: number; initDockX: number; initDockY: number } | null>(null);

  // Mouse Drag handlers
  const handleMouseDown = (e: React.MouseEvent) => {
    // Only drag from handle or dock body, not buttons
    if ((e.target as HTMLElement).closest('button')) return;

    dragStartRef.current = {
      startX: e.clientX,
      startY: e.clientY,
      initDockX: dockPosition.x,
      initDockY: dockPosition.y,
    };
    setIsDragging(true);

    const handleMouseMove = (moveEvent: MouseEvent) => {
      if (!dragStartRef.current) return;
      const dx = moveEvent.clientX - dragStartRef.current.startX;
      const dy = moveEvent.clientY - dragStartRef.current.startY;

      const newX = Math.max(4, Math.min(window.innerWidth - 65, dragStartRef.current.initDockX + dx));
      const newY = Math.max(35, Math.min(window.innerHeight - 150, dragStartRef.current.initDockY + dy));

      onMoveDock({ x: newX, y: newY });
    };

    const handleMouseUp = () => {
      setIsDragging(false);
      dragStartRef.current = null;
      window.removeEventListener('mousemove', handleMouseMove);
      window.removeEventListener('mouseup', handleMouseUp);
      onDockDragEnd?.();
    };

    window.addEventListener('mousemove', handleMouseMove);
    window.addEventListener('mouseup', handleMouseUp);
  };

  // Touch Drag handlers
  const handleTouchStart = (e: React.TouchEvent) => {
    if ((e.target as HTMLElement).closest('button')) return;
    if (e.touches.length !== 1) return;

    const touch = e.touches[0];
    dragStartRef.current = {
      startX: touch.clientX,
      startY: touch.clientY,
      initDockX: dockPosition.x,
      initDockY: dockPosition.y,
    };
    setIsDragging(true);
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (!dragStartRef.current || e.touches.length !== 1) return;
    const touch = e.touches[0];
    const dx = touch.clientX - dragStartRef.current.startX;
    const dy = touch.clientY - dragStartRef.current.startY;

    const newX = Math.max(4, Math.min(window.innerWidth - 65, dragStartRef.current.initDockX + dx));
    const newY = Math.max(35, Math.min(window.innerHeight - 150, dragStartRef.current.initDockY + dy));

    onMoveDock({ x: newX, y: newY });
  };

  const handleTouchEnd = () => {
    setIsDragging(false);
    dragStartRef.current = null;
    onDockDragEnd?.();
  };

  // Check if a window is open
  const isWindowOpened = (id: WindowId): boolean => {
    return windows.some((w) => w.id === id && w.isOpen);
  };

  // Check if a window is focused/active
  const isWindowActive = (id: WindowId): boolean => {
    const activeWin = windows
      .filter((w) => w.isOpen && !w.isMinimized)
      .sort((a, b) => b.zIndex - a.zIndex)[0];
    return activeWin?.id === id;
  };

  const dockItems: Array<{ id: WindowId; label: string; icon: React.ReactNode }> = [
    { id: 'home', label: 'Home', icon: <Home className="w-5 h-5" /> },
    { id: 'apps', label: 'Aplicativos', icon: <Smartphone className="w-5 h-5" /> },
    { id: 'windows', label: 'Janelas', icon: <AppWindow className="w-5 h-5" /> },
    { id: 'files', label: 'Arquivos', icon: <Folder className="w-5 h-5" /> },
    { id: 'games', label: 'Jogos', icon: <Gamepad2 className="w-5 h-5" /> },
    { id: 'settings', label: 'Configurações', icon: <Settings className="w-5 h-5" /> },
  ];

  const posMode = eye === 'mono' ? 'fixed' : 'absolute';

  const dockScale = spatialProjection?.scale ?? 1.0;
  const dockStyle: React.CSSProperties =
    spatialProjection && isAnchored && !isDragging && !isPinchGrabbed
      ? {
          position: posMode,
          left: `${spatialProjection.x}px`,
          top: `${spatialProjection.y}px`,
          transform: `scale(${dockScale}) rotateX(${spatialProjection.rotateX}deg) rotateY(${spatialProjection.rotateY}deg) rotateZ(${spatialProjection.rotateZ}deg)`,
          transformStyle: 'preserve-3d',
          transition: 'transform 0.04s linear, left 0.04s linear, top 0.04s linear',
        }
      : {
          position: posMode,
          left: `${dockPosition.x}px`,
          top: `${dockPosition.y}px`,
          transition: isDragging || isPinchGrabbed ? 'none' : 'box-shadow 0.2s',
        };

  return (
    <>
      <aside
        id={eye === 'mono' || eye === 'left' ? 'ubunturm-sidebar-dock' : `ubunturm-sidebar-dock-${eye}`}
        aria-label="Barra Lateral UbuntuRM"
        onMouseDown={handleMouseDown}
        onTouchStart={handleTouchStart}
        onTouchMove={handleTouchMove}
        onTouchEnd={handleTouchEnd}
        style={dockStyle}
        className={`${posMode} z-40 flex flex-col items-center py-2 px-1.5 rounded-2xl bg-[#1e1a22]/80 backdrop-blur-xl border border-white/15 shadow-2xl select-none pointer-events-auto ${
          isPinchGrabbed
            ? 'ring-2 ring-cyan-400 shadow-[0_0_35px_rgba(0,229,255,0.5)] scale-[1.02] cursor-grabbing'
            : isDragging
            ? 'shadow-2xl shadow-[#E95420]/30 ring-1 ring-[#E95420]/50 cursor-grabbing'
            : 'cursor-default'
        }`}
      >
        {/* Pinch moving indicator tag */}
        {isPinchGrabbed && (
          <div className="absolute -top-7 px-2.5 py-0.5 rounded-full bg-cyan-950/90 border border-cyan-400 text-cyan-200 text-[10px] font-mono whitespace-nowrap shadow-xl flex items-center gap-1 animate-pulse pointer-events-none">
            <GripHorizontal className="w-3 h-3 text-cyan-300" />
            <span>DOCK MÓVEL</span>
          </div>
        )}

        {/* Top Controls: Drag Grip and Spatial Wall Anchor Pin */}
        <div className="w-full flex flex-col items-center gap-1 mb-1">
          <div
            id="dock-drag-handle"
            className="w-full flex items-center justify-center py-0.5 cursor-grab active:cursor-grabbing text-neutral-400 hover:text-white transition-colors group"
            title="Arraste ou pince para mover a Dock pelo espaço"
          >
            <GripHorizontal className="w-4 h-2.5 group-hover:text-cyan-400 transition-colors" />
          </div>

          <div className="flex items-center gap-1">
            <button
              id="btn-dock-anchor"
              onClick={onToggleDockAnchor}
              title={
                !isAnchored || trackingMode === 'head_locked'
                  ? 'Modo Preso na Tela (Segue a visão). Clique para ancorar no espaço com 3DoF.'
                  : trackingMode === '3dof'
                  ? '3DoF Ativo: Painel PARADO NO ESPAÇO REAL (Não segue a cabeça). Clique para modo 6DoF.'
                  : '6DoF Ativo: Painel com Rastreamento 3D + Profundidade. Clique para fixar na Tela.'
              }
              className={`px-1.5 h-5 rounded-md flex items-center gap-1 text-[8px] font-mono font-bold transition-all cursor-pointer ${
                pinchHoveredButtonId === 'btn-dock-anchor'
                  ? 'bg-cyan-500 text-white ring-2 ring-cyan-300 scale-110 shadow-md shadow-cyan-500/50'
                  : !isAnchored || trackingMode === 'head_locked'
                  ? 'bg-white/5 hover:bg-white/15 text-neutral-400 hover:text-neutral-200 border border-white/10'
                  : trackingMode === '3dof'
                  ? 'bg-cyan-500/25 border border-cyan-400/60 text-cyan-300 hover:bg-cyan-500/35 shadow-[0_0_8px_rgba(6,182,212,0.3)]'
                  : 'bg-purple-500/25 border border-purple-400/60 text-purple-300 hover:bg-purple-500/35 shadow-[0_0_8px_rgba(168,85,247,0.3)]'
              }`}
            >
              <Pin className={`w-3 h-3 ${
                !isAnchored || trackingMode === 'head_locked'
                  ? 'text-neutral-400'
                  : trackingMode === '3dof'
                  ? 'fill-cyan-400/40 text-cyan-300'
                  : 'fill-purple-400/40 text-purple-300'
              }`} />
              <span>
                {!isAnchored || trackingMode === 'head_locked'
                  ? 'TELA'
                  : trackingMode === '3dof'
                  ? '3DoF'
                  : '6DoF'}
              </span>
            </button>

            {isAnchored && onRecenterDock && (
              <button
                id="btn-dock-recenter"
                onClick={onRecenterDock}
                title="Recentralizar Dock na sua frente agora"
                className="w-5 h-5 rounded-md flex items-center justify-center bg-white/5 hover:bg-white/15 text-neutral-300 hover:text-cyan-300 border border-white/10 transition-colors cursor-pointer"
              >
                <Crosshair className="w-2.5 h-2.5" />
              </button>
            )}
          </div>
        </div>

        {/* UbuntuRM Launcher Logo Icon (Opens UbuntuRM Main Menu) */}
        <button
          id="btn-ubunturm-launcher"
          onClick={onToggleMainMenu}
          title="Abrir Menu Principal UbuntuRM"
          className={`relative w-11 h-11 rounded-xl my-1 flex items-center justify-center transition-all cursor-pointer group ${
            pinchHoveredButtonId === 'btn-ubunturm-launcher'
              ? 'ring-2 ring-cyan-400 shadow-lg shadow-cyan-500/50 scale-110 bg-[#E95420]'
              : isMainMenuOpen
              ? 'bg-gradient-to-tr from-[#E95420] to-[#77216F] text-white shadow-lg shadow-[#E95420]/40 scale-105 ring-2 ring-white/30'
              : 'bg-white/10 hover:bg-white/20 text-[#E95420] hover:scale-105'
          }`}
        >
          {/* Linux / Ubuntu stylized circular symbol */}
          <div className="w-6 h-6 rounded-full border-2 border-current flex items-center justify-center p-0.5">
            <div className="w-2 h-2 rounded-full bg-current" />
          </div>
          <span className="sr-only">Menu Principal</span>
        </button>

        {/* Divider */}
        <div className="w-6 h-[1px] bg-white/15 mb-2" />

        {/* Main Dock Items */}
        <nav className="flex flex-col gap-2 items-center" aria-label="Navegação rápida">
          {dockItems.map((item) => {
            const active = isWindowActive(item.id);
            const opened = isWindowOpened(item.id);
            const isButtonPinchHovered = pinchHoveredButtonId === `dock-btn-${item.id}`;

            return (
              <div key={item.id} className="relative group flex items-center">
                {/* Active Indicator Dot */}
                {opened && (
                  <div
                    className={`absolute -left-2.5 w-1.5 h-1.5 rounded-full transition-all ${
                      active ? 'bg-[#E95420] shadow-sm shadow-[#E95420]' : 'bg-neutral-400'
                    }`}
                  />
                )}

                <button
                  id={`dock-btn-${item.id}`}
                  onClick={() => onOpenWindow(item.id)}
                  title={item.label}
                  className={`w-10 h-10 rounded-xl flex items-center justify-center transition-all cursor-pointer ${
                    isButtonPinchHovered
                      ? 'ring-2 ring-cyan-400 shadow-lg shadow-cyan-500/50 scale-115 bg-[#E95420] text-white'
                      : active
                      ? 'bg-[#E95420] text-white shadow-lg shadow-[#E95420]/30 scale-105'
                      : 'bg-white/5 hover:bg-white/15 text-neutral-300 hover:text-white hover:scale-105'
                  }`}
                >
                  {item.icon}
                </button>

                {/* Tooltip on right */}
                <span className="absolute left-13 px-2.5 py-1 rounded-lg bg-black/85 backdrop-blur-md border border-white/15 text-white text-[11px] whitespace-nowrap opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-50 shadow-xl">
                  {item.label}
                </span>
              </div>
            );
          })}
        </nav>

        {/* Divider */}
        <div className="w-6 h-[1px] bg-white/15 my-2" />

        {/* Quick Camera Switch Button */}
        <button
          id="btn-dock-quick-camera"
          onClick={onToggleCameraFacing}
          title={`Alternar para Câmera ${cameraFacing === 'environment' ? 'Frontal' : 'Traseira'}`}
          className={`w-10 h-10 rounded-xl flex items-center justify-center transition-all cursor-pointer hover:scale-105 group relative ${
            pinchHoveredButtonId === 'btn-dock-quick-camera'
              ? 'ring-2 ring-cyan-400 shadow-lg shadow-cyan-500/50 scale-115 bg-white/20 text-white'
              : 'bg-white/5 hover:bg-white/15 text-neutral-300 hover:text-white'
          }`}
        >
          <Camera className="w-4 h-4 text-emerald-400" />
          <span className="absolute left-13 px-2.5 py-1 rounded-lg bg-black/85 backdrop-blur-md border border-white/15 text-white text-[11px] whitespace-nowrap opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-50 shadow-xl">
            Câmera {cameraFacing === 'environment' ? 'Frontal' : 'Traseira'}
          </span>
        </button>

        {/* Bottom Drag Grip */}
        <div
          id="dock-drag-handle-bottom"
          className="w-full flex items-center justify-center py-1 mt-1 cursor-grab active:cursor-grabbing text-neutral-500 hover:text-white transition-colors group"
          title="Arraste ou pince para mover a Dock"
        >
          <GripHorizontal className="w-4 h-2.5 group-hover:text-cyan-400 transition-colors" />
        </div>
      </aside>

      {/* Spatial Radar Indicator if Dock is anchored and turned off-screen */}
      {spatialProjection?.isOffscreen && isAnchored && !isDragging && !isPinchGrabbed && (
        <div
          onClick={() => {
            if (onRecenterDock) {
              onRecenterDock();
            } else {
              gyroscopeSystem.recenter();
            }
          }}
          title="A Dock está parada no espaço físico aqui. Clique para recentralizar na sua frente."
          className={`fixed z-50 flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-[#1c1622]/95 border border-cyan-400 text-cyan-200 text-xs font-mono backdrop-blur-md shadow-2xl cursor-pointer hover:scale-105 transition-all pointer-events-auto ${
            spatialProjection.offscreenDirection === 'left'
              ? 'left-3 top-1/2 -translate-y-1/2'
              : spatialProjection.offscreenDirection === 'right'
              ? 'right-3 top-1/2 -translate-y-1/2'
              : spatialProjection.offscreenDirection === 'up'
              ? 'top-12 left-1/2 -translate-x-1/2'
              : 'bottom-6 left-1/2 -translate-x-1/2'
          }`}
        >
          <Pin className="w-3.5 h-3.5 fill-cyan-400 text-cyan-300 animate-pulse" />
          <span className="font-bold text-[11px]">DOCK {trackingMode === '6dof' ? '6DoF' : '3DoF'}</span>
          <span className="text-[10px] text-cyan-400 opacity-80">
            {Math.round(spatialProjection.distanceDegrees)}°
          </span>
          <span className="text-[10px] text-neutral-300 underline ml-1">Trazer</span>
        </div>
      )}
    </>
  );
};
