import React, { useEffect, useState, useRef } from 'react';
import { HandTrackingData } from '../../types';
import { handTrackingSystem } from './HandTrackingSystem';
import { cursorSystem, CursorState } from '../GestureSystem/CursorSystem';
import { airClickSystem, AirClickState } from '../GestureSystem/AirClickSystem';
import { Crosshair, Move, ArrowUpDown, X, MousePointerClick, Minus, Square, Sparkles } from 'lucide-react';

interface HandTrackingHUDProps {
  enabled: boolean;
  eye?: 'left' | 'right' | 'mono';
  isPinchMovingWindow?: boolean;
  grabbedWindowName?: string | null;
  isPinchMovingDock?: boolean;
  isPinchScrolling?: boolean;
  scrollDirection?: 'up' | 'down' | 'idle';
  isHoveringWindowControl?: 'close' | 'minimize' | 'maximize' | null;
}

export const HandTrackingHUD: React.FC<HandTrackingHUDProps> = ({
  enabled,
  eye = 'mono',
  isPinchMovingWindow = false,
  grabbedWindowName = null,
  isPinchMovingDock = false,
  isPinchScrolling = false,
  scrollDirection = 'idle',
  isHoveringWindowControl = null,
}) => {
  const [data, setData] = useState<HandTrackingData | null>(null);
  const [cursorState, setCursorState] = useState<CursorState>(cursorSystem.getState());
  const [airClickState, setAirClickState] = useState<AirClickState>('idle');
  const [airProgress, setAirProgress] = useState<number>(0);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    if (canvasRef.current) {
      const unbind = handTrackingSystem.bindCanvas(canvasRef.current);
      return () => {
        unbind();
      };
    }
  }, [enabled]);

  useEffect(() => {
    const unsubTrack = handTrackingSystem.subscribe((newData) => {
      setData(newData);
    });

    const unsubCursor = cursorSystem.subscribe((newCursor) => {
      setCursorState(newCursor);
    });

    const unsubAir = airClickSystem.onStateChange((state, progress) => {
      setAirClickState(state);
      setAirProgress(progress);
    });

    return () => {
      unsubTrack();
      unsubCursor();
      unsubAir();
    };
  }, []);

  if (!enabled) return null;

  const isPinching = data?.isPinching ?? false;
  const cursorX = isPinching
    ? (data?.pinchCenter?.x ?? data?.fingers.index.tip.x ?? 0.5) * 100
    : (data?.fingers.index.tip.x ?? cursorState.normX) * 100;
  const cursorY = isPinching
    ? (data?.pinchCenter?.y ?? data?.fingers.index.tip.y ?? 0.5) * 100
    : (data?.fingers.index.tip.y ?? cursorState.normY) * 100;

  const isAirClickPushed = airClickState === 'pushing_forward' || airClickState === 'returning';
  const isClickFired = cursorState.isPressedAnimation || airClickState === 'clicked';

  return (
    <div
      id={eye === 'mono' ? 'hand-tracking-hud' : `hand-tracking-hud-${eye}`}
      className={`${eye === 'mono' ? 'fixed' : 'absolute'} inset-0 pointer-events-none z-30 overflow-hidden font-mono select-none`}
    >
      {/* Canvas Aura Neon Skeleton Overlay */}
      <canvas
        id={eye === 'mono' ? 'canvas' : `canvas-${eye}`}
        ref={canvasRef}
        className="absolute top-0 left-0 w-full h-full object-cover pointer-events-none z-2"
      />

      {/* Spatial Pointer / Gesture Reticle */}
      {data && (
        <>
          <div
            className="absolute -translate-x-1/2 -translate-y-1/2 transition-transform duration-75 flex items-center justify-center pointer-events-none"
            style={{
              left: `${cursorX}%`,
              top: `${cursorY}%`,
            }}
          >
            {/* Air Click Ripple Ring when Click fires */}
            {isClickFired && (
              <div className="absolute w-16 h-16 rounded-full border-2 border-emerald-400/90 animate-ping pointer-events-none bg-emerald-400/20" />
            )}

            {/* Main Pointer Reticle */}
            <div
              className={`rounded-full border-2 flex items-center justify-center transition-all duration-100 ${
                isClickFired
                  ? 'w-11 h-11 border-emerald-300 bg-emerald-500/50 shadow-[0_0_30px_rgba(52,211,153,0.9)] scale-90 ring-4 ring-emerald-400/80'
                  : isAirClickPushed
                  ? 'w-10 h-10 border-amber-300 bg-amber-500/40 shadow-[0_0_25px_rgba(251,191,36,0.8)] scale-110'
                  : isHoveringWindowControl === 'close'
                  ? 'w-9 h-9 border-red-400 bg-red-500/40 shadow-[0_0_25px_rgba(239,68,68,0.8)] scale-125 ring-2 ring-red-400'
                  : isHoveringWindowControl === 'minimize'
                  ? 'w-9 h-9 border-amber-400 bg-amber-500/40 shadow-[0_0_20px_rgba(245,158,11,0.7)] scale-125'
                  : isHoveringWindowControl === 'maximize'
                  ? 'w-9 h-9 border-cyan-400 bg-cyan-500/40 shadow-[0_0_20px_rgba(6,182,212,0.7)] scale-125'
                  : isPinchScrolling
                  ? 'w-9 h-9 border-indigo-400 bg-indigo-500/40 shadow-[0_0_25px_rgba(99,102,241,0.8)] scale-125 animate-pulse'
                  : isPinchMovingWindow || isPinchMovingDock
                  ? 'w-9 h-9 border-cyan-400 bg-cyan-500/40 shadow-[0_0_25px_rgba(0,229,255,0.7)] scale-125'
                  : isPinching
                  ? 'w-9 h-9 border-emerald-400 bg-emerald-500/30 scale-125 shadow-[0_0_20px_rgba(52,211,153,0.5)]'
                  : cursorState.isHoveringButton
                  ? 'w-9 h-9 border-cyan-300 bg-cyan-500/30 scale-115 shadow-[0_0_20px_rgba(0,229,255,0.6)] ring-2 ring-cyan-400/60'
                  : 'w-7 h-7 border-[#E95420] bg-[#E95420]/10 scale-100'
              }`}
            >
              {isClickFired ? (
                <Sparkles className="w-5 h-5 text-emerald-100 animate-spin" />
              ) : isHoveringWindowControl === 'close' ? (
                <X className="w-4 h-4 text-red-200 animate-pulse font-bold" />
              ) : isHoveringWindowControl === 'minimize' ? (
                <Minus className="w-4 h-4 text-amber-200" />
              ) : isHoveringWindowControl === 'maximize' ? (
                <Square className="w-3.5 h-3.5 text-cyan-200" />
              ) : isPinchScrolling ? (
                <ArrowUpDown className="w-4 h-4 text-indigo-200 animate-bounce" />
              ) : isPinchMovingWindow || isPinchMovingDock ? (
                <Move className="w-4 h-4 text-cyan-200 animate-pulse" />
              ) : cursorState.isHoveringButton ? (
                <MousePointerClick className="w-4 h-4 text-cyan-200" />
              ) : (
                <Crosshair className="w-4 h-4 text-white" />
              )}
            </div>

            {/* Contextual Spatial Badges */}
            {isClickFired ? (
              <span className="absolute -top-7 text-[10px] font-sans font-black bg-emerald-950/95 border border-emerald-400 text-emerald-200 px-3 py-0.5 rounded-full whitespace-nowrap shadow-xl shadow-emerald-500/50 flex items-center gap-1 scale-110">
                <span>✓ CLIQUE AIR CLICK!</span>
              </span>
            ) : isAirClickPushed ? (
              <span className="absolute -top-7 text-[9px] font-sans font-bold bg-amber-950/95 border border-amber-400 text-amber-200 px-2.5 py-0.5 rounded-full whitespace-nowrap shadow-xl flex items-center gap-1.5 animate-pulse">
                <span className="w-2 h-2 rounded-full bg-amber-400 animate-ping" />
                <span>☝️ FRENTE ➔ RETORNE P/ CLICAR ({Math.round(airProgress * 100)}%)</span>
              </span>
            ) : isHoveringWindowControl === 'close' ? (
              <span className="absolute -top-7 text-[10px] font-sans font-bold bg-red-950/95 border border-red-400 text-red-100 px-2.5 py-0.5 rounded-full whitespace-nowrap flex items-center gap-1 shadow-xl shadow-red-500/40">
                <X className="w-3 h-3 text-red-300" />
                <span>AIR CLICK (X) FECHAR</span>
              </span>
            ) : isHoveringWindowControl === 'minimize' ? (
              <span className="absolute -top-7 text-[10px] font-sans font-bold bg-amber-950/95 border border-amber-400 text-amber-100 px-2.5 py-0.5 rounded-full whitespace-nowrap flex items-center gap-1 shadow-xl">
                <Minus className="w-3 h-3 text-amber-300" />
                <span>AIR CLICK MINIMIZAR</span>
              </span>
            ) : isHoveringWindowControl === 'maximize' ? (
              <span className="absolute -top-7 text-[10px] font-sans font-bold bg-cyan-950/95 border border-cyan-400 text-cyan-100 px-2.5 py-0.5 rounded-full whitespace-nowrap flex items-center gap-1 shadow-xl">
                <Square className="w-3 h-3 text-cyan-300" />
                <span>AIR CLICK MAXIMIZAR</span>
              </span>
            ) : isPinchScrolling ? (
              <span className="absolute -top-7 text-[10px] font-sans font-semibold bg-indigo-950/95 border border-indigo-400 text-indigo-200 px-2.5 py-0.5 rounded-full whitespace-nowrap flex items-center gap-1.5 shadow-xl shadow-indigo-500/30 animate-pulse">
                <ArrowUpDown className="w-3 h-3 text-indigo-300" />
                <span>
                  🤏 ROLANDO: {scrollDirection === 'up' ? '▲ SUBINDO' : scrollDirection === 'down' ? '▼ DESCENDO' : 'VERTICAL'}
                </span>
              </span>
            ) : isPinchMovingWindow ? (
              <span className="absolute -top-7 text-[10px] font-sans font-semibold bg-cyan-950/95 border border-cyan-400 text-cyan-200 px-2.5 py-0.5 rounded-full whitespace-nowrap flex items-center gap-1.5 shadow-xl shadow-cyan-500/30 animate-pulse">
                <Move className="w-3 h-3 text-cyan-300" />
                <span>🤏 ARRASTANDO: {grabbedWindowName?.toUpperCase() || 'JANELA'}</span>
              </span>
            ) : isPinchMovingDock ? (
              <span className="absolute -top-7 text-[10px] font-sans font-semibold bg-cyan-950/95 border border-cyan-400 text-cyan-200 px-2.5 py-0.5 rounded-full whitespace-nowrap flex items-center gap-1.5 shadow-xl shadow-cyan-500/30 animate-pulse">
                <Move className="w-3 h-3 text-cyan-300" />
                <span>🤏 ARRASTANDO DOCK</span>
              </span>
            ) : cursorState.hoveredLabel ? (
              <span className="absolute -top-7 text-[9px] font-sans font-bold bg-neutral-950/90 border border-cyan-400 text-cyan-200 px-2.5 py-0.5 rounded-full whitespace-nowrap flex items-center gap-1.5 shadow-xl shadow-cyan-500/20">
                <span className="text-amber-400">☝️</span>
                <span>{cursorState.hoveredLabel} (frente ➔ trás)</span>
              </span>
            ) : isPinching ? (
              <span className="absolute -top-6 text-[10px] bg-emerald-950/80 border border-emerald-400 text-emerald-200 px-2 py-0.5 rounded whitespace-nowrap">
                🤏 PINÇA (ARRASTAR)
              </span>
            ) : null}
          </div>

          {/* Palm Center Node */}
          <div
            className="absolute -translate-x-1/2 -translate-y-1/2 w-3.5 h-3.5 rounded-full border border-cyan-400/50 bg-cyan-500/20"
            style={{
              left: `${data.palm.center.x * 100}%`,
              top: `${data.palm.center.y * 100}%`,
            }}
          />
        </>
      )}
    </div>
  );
};
