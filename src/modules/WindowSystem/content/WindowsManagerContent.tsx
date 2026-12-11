import React from 'react';
import { WindowState, WindowId } from '../../../types';
import { AppWindow, Eye, Minus, X, LayoutGrid, CheckCircle } from 'lucide-react';

interface WindowsManagerContentProps {
  windows: WindowState[];
  onFocusWindow: (id: WindowId | string) => void;
  onToggleMinimize: (id: WindowId | string) => void;
  onCloseWindow: (id: WindowId | string) => void;
  onCascadeWindows: () => void;
}

export const WindowsManagerContent: React.FC<WindowsManagerContentProps> = ({
  windows,
  onFocusWindow,
  onToggleMinimize,
  onCloseWindow,
  onCascadeWindows,
}) => {
  const openWindows = windows.filter((w) => w.isOpen);

  return (
    <div className="p-4 h-full flex flex-col text-white overflow-hidden">
      {/* Top action bar */}
      <div className="flex items-center justify-between pb-3 border-b border-white/10 shrink-0">
        <div>
          <h3 className="text-sm font-bold flex items-center gap-2">
            <AppWindow className="w-4 h-4 text-[#E95420]" />
            <span>Gerenciador de Janelas MR</span>
          </h3>
          <p className="text-[10px] text-neutral-400">
            {openWindows.length} janelas ativas projetadas no campo de visão
          </p>
        </div>

        <button
          onClick={onCascadeWindows}
          className="px-3 py-1.5 rounded-lg bg-white/5 hover:bg-white/10 border border-white/10 text-xs text-neutral-200 flex items-center gap-1.5 cursor-pointer transition-colors"
        >
          <LayoutGrid className="w-3.5 h-3.5 text-[#E95420]" />
          <span>Organizar Janelas</span>
        </button>
      </div>

      {/* Windows list */}
      <div className="flex-1 overflow-y-auto pt-3 space-y-2">
        {openWindows.length === 0 ? (
          <div className="p-8 text-center text-neutral-400 text-xs">
            Nenhuma janela aberta no momento. Abra janelas através da barra lateral ou menu.
          </div>
        ) : (
          openWindows.map((win) => (
            <div
              key={win.id}
              className="p-3 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 flex items-center justify-between transition-all"
            >
              <div
                onClick={() => onFocusWindow(win.id)}
                className="flex items-center gap-3 cursor-pointer flex-1 min-w-0"
              >
                <div className="w-8 h-8 rounded-lg bg-[#E95420]/20 flex items-center justify-center text-[#E95420] shrink-0">
                  <AppWindow className="w-4 h-4" />
                </div>
                <div className="min-w-0">
                  <p className="text-xs font-semibold text-white truncate">{win.title}</p>
                  <p className="text-[10px] text-neutral-400">
                    {win.isMinimized ? 'Minimizada na barra' : `Posição: X:${Math.round(win.position.x)}, Y:${Math.round(win.position.y)}`}
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-1.5 shrink-0 ml-2">
                <button
                  onClick={() => onFocusWindow(win.id)}
                  title="Trazer para frente"
                  className="p-1.5 rounded-lg bg-white/5 hover:bg-white/15 text-neutral-300 cursor-pointer"
                >
                  <Eye className="w-3.5 h-3.5" />
                </button>
                <button
                  onClick={() => onToggleMinimize(win.id)}
                  title={win.isMinimized ? 'Restaurar' : 'Minimizar'}
                  className="p-1.5 rounded-lg bg-white/5 hover:bg-white/15 text-neutral-300 cursor-pointer"
                >
                  <Minus className="w-3.5 h-3.5" />
                </button>
                <button
                  onClick={() => onCloseWindow(win.id)}
                  title="Fechar janela"
                  className="p-1.5 rounded-lg bg-red-500/10 hover:bg-red-500/20 text-red-400 cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          ))
        )}
      </div>
    </div>
  );
};
