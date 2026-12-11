import React, { useRef, useState, useEffect, useCallback } from 'react';
import { WindowState } from '../../types';
import { Minus, Square, Copy, X, Move, Sparkles, Pin, Compass } from 'lucide-react';
import * as LucideIcons from 'lucide-react';
import { SpatialProjection } from '../Sensors/GyroscopeSystem';

interface VirtualWindowProps {
  windowState: WindowState;
  onFocus: (id: string) => void;
  onClose: (id: string) => void;
  onMinimize: (id: string) => void;
  onMaximizeToggle: (id: string) => void;
  onMove: (id: string, x: number, y: number) => void;
  onDragEnd?: (id: string) => void;
  onToggleAnchor?: (id: string) => void;
  uiOpacity: number;
  glassBlur: boolean;
  gyroOffset?: { x: number; y: number; rotateX: number; rotateY: number };
  spatialProjection?: SpatialProjection;
  isPinchGrabbed?: boolean;
  pinchHoveredBtnId?: string | null;
  eye?: 'left' | 'right' | 'mono';
  children: React.ReactNode;
}

export const VirtualWindow: React.FC<VirtualWindowProps> = ({
  windowState,
  onFocus,
  onClose,
  onMinimize,
  onMaximizeToggle,
  onMove,
  onDragEnd,
  onToggleAnchor,
  uiOpacity,
  glassBlur,
  gyroOffset,
  spatialProjection,
  isPinchGrabbed = false,
  pinchHoveredBtnId = null,
  eye = 'mono',
  children,
}) => {
  const windowRef = useRef<HTMLDivElement | null>(null);
  const dragStartRef = useRef<{ startX: number; startY: number; initWinX: number; initWinY: number } | null>(null);
  const [isDragging, setIsDragging] = useState(false);

  // Dynamic icon resolver from lucide
  const getIcon = (name: string) => {
    const IconComp = (LucideIcons as any)[name] || LucideIcons.AppWindow;
    return <IconComp className="w-3.5 h-3.5 text-[#E95420]" />;
  };

  // Mouse Drag handlers
  const handleMouseDown = (e: React.MouseEvent) => {
    // Only drag on titlebar
    onFocus(windowState.id);
    if (windowState.isMaximized) return;

    dragStartRef.current = {
      startX: e.clientX,
      startY: e.clientY,
      initWinX: windowState.position.x,
      initWinY: windowState.position.y,
    };
    setIsDragging(true);

    const handleMouseMove = (moveEvent: MouseEvent) => {
      if (!dragStartRef.current) return;
      const dx = moveEvent.clientX - dragStartRef.current.startX;
      const dy = moveEvent.clientY - dragStartRef.current.startY;
      
      const newX = Math.max(10, Math.min(window.innerWidth - 100, dragStartRef.current.initWinX + dx));
      const newY = Math.max(35, Math.min(window.innerHeight - 80, dragStartRef.current.initWinY + dy));
      
      onMove(windowState.id, newX, newY);
    };

    const handleMouseUp = () => {
      setIsDragging(false);
      dragStartRef.current = null;
      window.removeEventListener('mousemove', handleMouseMove);
      window.removeEventListener('mouseup', handleMouseUp);
      onDragEnd?.(windowState.id);
    };

    window.addEventListener('mousemove', handleMouseMove);
    window.addEventListener('mouseup', handleMouseUp);
  };

  // Touch Drag handlers
  const handleTouchStart = (e: React.TouchEvent) => {
    onFocus(windowState.id);
    if (windowState.isMaximized) return;
    const touch = e.touches[0];
    if (!touch) return;

    dragStartRef.current = {
      startX: touch.clientX,
      startY: touch.clientY,
      initWinX: windowState.position.x,
      initWinY: windowState.position.y,
    };
    setIsDragging(true);
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (!dragStartRef.current || windowState.isMaximized) return;
    const touch = e.touches[0];
    if (!touch) return;

    const dx = touch.clientX - dragStartRef.current.startX;
    const dy = touch.clientY - dragStartRef.current.startY;

    const newX = Math.max(10, Math.min(window.innerWidth - 100, dragStartRef.current.initWinX + dx));
    const newY = Math.max(35, Math.min(window.innerHeight - 80, dragStartRef.current.initWinY + dy));

    onMove(windowState.id, newX, newY);
  };

  const handleTouchEnd = () => {
    setIsDragging(false);
    dragStartRef.current = null;
    onDragEnd?.(windowState.id);
  };

  if (!windowState.isOpen || windowState.isMinimized) {
    return null;
  }

  const isAnchored = windowState.worldAnchor ? windowState.worldAnchor.isAnchored : true;

  // Calculate spatial gyroscope transform for fallback relative parallax
  const gyroTransform = !windowState.isMaximized && gyroOffset
    ? `translate3d(${gyroOffset.x}px, ${gyroOffset.y}px, 0px) rotateX(${gyroOffset.rotateX}deg) rotateY(${gyroOffset.rotateY}deg)`
    : undefined;

  const posMode = eye === 'mono' ? 'fixed' : 'absolute';

  // Calculate layout style based on spatial projection (Wall Anchoring) vs Maximized vs Dragging
  const style: React.CSSProperties = windowState.isMaximized
    ? {
        position: posMode,
        left: eye === 'mono' ? '72px' : '52px',
        top: '38px',
        width: eye === 'mono' ? 'calc(100vw - 82px)' : 'calc(100% - 60px)',
        height: eye === 'mono' ? 'calc(100vh - 48px)' : 'calc(100% - 48px)',
        zIndex: windowState.zIndex,
      }
    : spatialProjection && isAnchored && !isDragging && !isPinchGrabbed
    ? {
        position: posMode,
        left: `${spatialProjection.x}px`,
        top: `${spatialProjection.y}px`,
        width: `${windowState.size.width}px`,
        height: `${windowState.size.height}px`,
        maxWidth: eye === 'mono' ? 'calc(100vw - 80px)' : 'calc(100% - 20px)',
        maxHeight: eye === 'mono' ? 'calc(100vh - 50px)' : 'calc(100% - 50px)',
        zIndex: windowState.zIndex,
        transform: `scale(${spatialProjection.scale ?? 1.0}) rotateX(${spatialProjection.rotateX}deg) rotateY(${spatialProjection.rotateY}deg) rotateZ(${spatialProjection.rotateZ}deg)`,
        transformStyle: 'preserve-3d',
        transition: 'transform 0.04s linear, left 0.04s linear, top 0.04s linear',
      }
    : {
        position: posMode,
        left: `${windowState.position.x}px`,
        top: `${windowState.position.y}px`,
        width: `${windowState.size.width}px`,
        height: `${windowState.size.height}px`,
        maxWidth: eye === 'mono' ? 'calc(100vw - 80px)' : 'calc(100% - 20px)',
        maxHeight: eye === 'mono' ? 'calc(100vh - 50px)' : 'calc(100% - 50px)',
        zIndex: windowState.zIndex,
        transform: gyroTransform,
        transformStyle: 'preserve-3d',
        transition: isDragging || isPinchGrabbed ? 'none' : 'transform 0.08s ease-out, box-shadow 0.2s',
      };

  return (
    <div
      ref={windowRef}
      id={eye === 'mono' || eye === 'left' ? `window-${windowState.id}` : `window-${windowState.id}-${eye}`}
      style={style}
      onMouseDown={() => onFocus(windowState.id)}
      onTouchStart={() => onFocus(windowState.id)}
      className={`${posMode} flex flex-col rounded-2xl border transition-all duration-150 select-none overflow-hidden ${
        isPinchGrabbed
          ? 'ring-2 ring-cyan-400 ring-offset-2 ring-offset-black/50 shadow-[0_0_35px_rgba(0,229,255,0.45)] scale-[1.015]'
          : isDragging
          ? 'shadow-2xl shadow-[#E95420]/20 cursor-grabbing'
          : 'shadow-xl'
      } ${
        glassBlur ? 'backdrop-blur-xl' : 'backdrop-blur-none'
      } border-white/20`}
    >
      {/* Dynamic Background with translucent Ubuntu aubergine / dark slate tint */}
      <div
        className="absolute inset-0 pointer-events-none transition-opacity"
        style={{
          backgroundColor: `rgba(28, 22, 34, ${uiOpacity})`,
          boxShadow: 'inset 0 1px 1px 0 rgba(255, 255, 255, 0.15)',
        }}
      />

      {/* Futuristic Mixed Reality Edge Glow */}
      <div
        className={`absolute inset-0 rounded-2xl border pointer-events-none transition-colors ${
          isPinchGrabbed ? 'border-cyan-400/50' : 'border-[#E95420]/15'
        }`}
      />

      {/* Window Title Bar */}
      <div
        id={`titlebar-${windowState.id}`}
        onMouseDown={handleMouseDown}
        onTouchStart={handleTouchStart}
        onTouchMove={handleTouchMove}
        onTouchEnd={handleTouchEnd}
        className={`relative z-10 h-10 px-3 border-b border-white/10 flex items-center justify-between cursor-grab active:cursor-grabbing text-white shrink-0 transition-colors ${
          isPinchGrabbed ? 'bg-cyan-950/50' : 'bg-black/40'
        }`}
      >
        {/* Left: Window Icon + Title */}
        <div className="flex items-center gap-2 min-w-0 pointer-events-none">
          <div className="w-5 h-5 rounded-md bg-white/10 flex items-center justify-center shrink-0">
            {getIcon(windowState.iconName)}
          </div>
          <span className="text-xs font-semibold tracking-wide truncate">
            {windowState.title}
          </span>
          <span className="hidden sm:inline-block text-[9px] px-1.5 py-0.2 rounded bg-white/10 text-neutral-400 font-mono">
            MR
          </span>
          {isPinchGrabbed && (
            <span className="flex items-center gap-1 px-2 py-0.5 rounded-full bg-cyan-500/25 border border-cyan-400 text-cyan-200 text-[10px] font-mono animate-pulse shrink-0">
              <Move className="w-3 h-3 text-cyan-300" />
              <span className="hidden sm:inline">Pinça Segurando</span>
            </span>
          )}
        </div>

        {/* Right: Controls (Anchor Toggle, Minimize, Maximize, Close) */}
        <div className="flex items-center gap-1.5 shrink-0" onMouseDown={(e) => e.stopPropagation()}>
          {/* Wall Anchor Toggle Button */}
          <button
            id={`btn-anchor-${windowState.id}`}
            onClick={(e) => {
              e.stopPropagation();
              onToggleAnchor?.(windowState.id);
            }}
            title={
              isAnchored
                ? '6DoF Ativo: Janela fixada no espaço físico (Fica parada no mundo real ao mover a cabeça). Clique para soltar na tela.'
                : 'Modo Tela: Clique para fixar no espaço físico (6DoF / 3DoF).'
            }
            className={`px-2 py-1 rounded-lg flex items-center gap-1 text-[10px] font-mono transition-all cursor-pointer ${
              pinchHoveredBtnId === `btn-anchor-${windowState.id}`
                ? 'bg-cyan-500 text-white ring-2 ring-cyan-300 scale-110 shadow-lg shadow-cyan-500/50'
                : isAnchored
                ? 'bg-cyan-500/20 hover:bg-cyan-500/35 border border-cyan-400/40 text-cyan-200 shadow-[0_0_8px_rgba(6,182,212,0.25)]'
                : 'bg-white/5 hover:bg-white/15 text-neutral-400 hover:text-neutral-200'
            }`}
          >
            <Pin className={`w-3 h-3 ${isAnchored ? 'text-cyan-300 fill-cyan-400/40' : 'text-neutral-400'}`} />
            <span className="hidden sm:inline">
              {isAnchored ? '6DoF Fixo' : 'Tela'}
            </span>
          </button>

          {/* Minimize Button */}
          <button
            id={`btn-minimize-${windowState.id}`}
            onClick={(e) => {
              e.stopPropagation();
              onMinimize(windowState.id);
            }}
            title="Minimizar janela"
            className={`w-7 h-7 rounded-lg flex items-center justify-center transition-all cursor-pointer ${
              pinchHoveredBtnId === `btn-minimize-${windowState.id}`
                ? 'bg-amber-500 text-white ring-2 ring-amber-300 scale-115 shadow-lg shadow-amber-500/50'
                : 'bg-white/5 hover:bg-white/15 active:scale-90 text-neutral-300 hover:text-white'
            }`}
          >
            <Minus className="w-3.5 h-3.5" />
          </button>

          {/* Maximize / Restore Button */}
          <button
            id={`btn-maximize-${windowState.id}`}
            onClick={(e) => {
              e.stopPropagation();
              onMaximizeToggle(windowState.id);
            }}
            title={windowState.isMaximized ? 'Restaurar' : 'Maximizar'}
            className={`w-7 h-7 rounded-lg flex items-center justify-center transition-all cursor-pointer ${
              pinchHoveredBtnId === `btn-maximize-${windowState.id}`
                ? 'bg-cyan-500 text-white ring-2 ring-cyan-300 scale-115 shadow-lg shadow-cyan-500/50'
                : 'bg-white/5 hover:bg-white/15 active:scale-90 text-neutral-300 hover:text-white'
            }`}
          >
            <Square className="w-3 h-3" />
          </button>

          {/* Close Button ('X' clickable via pinch or touch) */}
          <button
            id={`btn-close-${windowState.id}`}
            onClick={(e) => {
              e.stopPropagation();
              onClose(windowState.id);
            }}
            title="Fechar janela (X)"
            className={`w-7 h-7 rounded-lg flex items-center justify-center transition-all cursor-pointer border ${
              pinchHoveredBtnId === `btn-close-${windowState.id}`
                ? 'bg-red-600 text-white ring-2 ring-red-400 scale-125 shadow-xl shadow-red-500/80 border-red-300 animate-pulse'
                : 'bg-red-500/20 hover:bg-red-500 active:scale-90 text-red-300 hover:text-white border-red-500/30'
            }`}
          >
            <X className="w-3.5 h-3.5 font-bold" />
          </button>
        </div>
      </div>

      {/* Content Area */}
      <div
        id={`window-content-${windowState.id}`}
        data-window-id={windowState.id}
        className="relative z-10 flex-1 overflow-hidden pointer-events-auto flex flex-col min-h-0"
      >
        {children}
      </div>
    </div>
  );
};
