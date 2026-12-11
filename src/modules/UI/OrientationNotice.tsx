import React, { useState, useEffect } from 'react';
import { Smartphone, RotateCw, X } from 'lucide-react';

export const OrientationNotice: React.FC = () => {
  const [isPortrait, setIsPortrait] = useState(false);
  const [isDismissed, setIsDismissed] = useState(false);

  useEffect(() => {
    const checkOrientation = () => {
      if (typeof window !== 'undefined') {
        setIsPortrait(window.innerHeight > window.innerWidth);
      }
    };

    checkOrientation();
    window.addEventListener('resize', checkOrientation);
    window.addEventListener('orientationchange', checkOrientation);

    return () => {
      window.removeEventListener('resize', checkOrientation);
      window.removeEventListener('orientationchange', checkOrientation);
    };
  }, []);

  if (!isPortrait || isDismissed) return null;

  return (
    <div
      id="orientation-notice-banner"
      className="fixed bottom-3 left-1/2 -translate-x-1/2 z-50 max-w-sm w-[92%] px-3.5 py-2.5 rounded-xl bg-[#1e1a22]/85 backdrop-blur-xl border border-white/20 text-white shadow-2xl flex items-center justify-between gap-3 animate-bounce select-none pointer-events-auto"
    >
      <div className="flex items-center gap-2.5">
        <div className="w-7 h-7 rounded-lg bg-[#E95420]/20 flex items-center justify-center text-[#E95420] shrink-0">
          <RotateCw className="w-4 h-4 animate-spin" />
        </div>
        <div className="text-[11px] leading-tight">
          <p className="font-semibold text-white">Modo Paisagem Recomendado</p>
          <p className="text-neutral-300 text-[10px]">
            Gire o celular na horizontal para visualização ampla em Realidade Mista.
          </p>
        </div>
      </div>

      <button
        onClick={() => setIsDismissed(true)}
        className="p-1 rounded-lg bg-white/5 hover:bg-white/10 text-neutral-400 hover:text-white cursor-pointer"
        title="Fechar aviso"
      >
        <X className="w-3.5 h-3.5" />
      </button>
    </div>
  );
};
