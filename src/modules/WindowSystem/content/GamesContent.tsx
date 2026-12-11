import React, { useState, useEffect } from 'react';
import { Play, Trophy, RotateCcw, Target, Sparkles, Crosshair } from 'lucide-react';

interface GameTarget {
  id: number;
  x: number; // percentage
  y: number; // percentage
  size: number;
  points: number;
}

export const GamesContent: React.FC = () => {
  const [isPlaying, setIsPlaying] = useState(false);
  const [score, setScore] = useState(0);
  const [timeLeft, setTimeLeft] = useState(25);
  const [targets, setTargets] = useState<GameTarget[]>([]);

  // Spawn targets
  useEffect(() => {
    if (!isPlaying) return;

    const spawnInterval = setInterval(() => {
      if (targets.length < 5) {
        const newTarget: GameTarget = {
          id: Date.now() + Math.random(),
          x: Math.floor(Math.random() * 70) + 15,
          y: Math.floor(Math.random() * 60) + 20,
          size: Math.floor(Math.random() * 20) + 40,
          points: 100,
        };
        setTargets((prev) => [...prev, newTarget]);
      }
    }, 900);

    return () => clearInterval(spawnInterval);
  }, [isPlaying, targets.length]);

  // Countdown timer
  useEffect(() => {
    if (!isPlaying) return;
    if (timeLeft <= 0) {
      setIsPlaying(false);
      return;
    }

    const timer = setInterval(() => {
      setTimeLeft((t) => t - 1);
    }, 1000);

    return () => clearInterval(timer);
  }, [isPlaying, timeLeft]);

  const startGame = () => {
    setScore(0);
    setTimeLeft(25);
    setTargets([]);
    setIsPlaying(true);
  };

  const hitTarget = (id: number, points: number) => {
    setScore((s) => s + points);
    setTargets((prev) => prev.filter((t) => t.id !== id));
  };

  return (
    <div className="p-4 h-full flex flex-col text-white overflow-hidden relative">
      {/* Game Header */}
      <div className="flex items-center justify-between pb-3 border-b border-white/10 shrink-0">
        <div>
          <h3 className="text-sm font-bold flex items-center gap-2">
            <Target className="w-4 h-4 text-[#E95420]" />
            <span>MR Target Strike</span>
          </h3>
          <p className="text-[10px] text-neutral-400">
            Acerte os alvos virtuais projetados sobre o ambiente real da sua câmera
          </p>
        </div>

        <div className="flex items-center gap-3">
          <div className="flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-black/40 border border-white/10 text-xs">
            <Trophy className="w-3.5 h-3.5 text-amber-400" />
            <span className="font-mono text-amber-300 font-bold">{score} pts</span>
          </div>

          <div className="px-2.5 py-1 rounded-lg bg-black/40 border border-white/10 text-xs font-mono">
            ⏱️ {timeLeft}s
          </div>
        </div>
      </div>

      {/* Game Playing Area */}
      <div className="flex-1 relative my-3 rounded-xl bg-black/30 border border-white/10 overflow-hidden flex items-center justify-center">
        {!isPlaying && (
          <div className="p-6 text-center max-w-xs flex flex-col items-center gap-3">
            <div className="w-14 h-14 rounded-2xl bg-gradient-to-tr from-[#E95420] to-[#77216F] flex items-center justify-center shadow-lg shadow-[#E95420]/30">
              <Crosshair className="w-7 h-7 text-white" />
            </div>
            <h4 className="text-base font-bold text-white">
              {score > 0 ? `Partida Encerrada! ${score} Pontos` : 'Pronto para Jogar em MR?'}
            </h4>
            <p className="text-xs text-neutral-300">
              Alvos espaciais translúcidos aparecerão no campo de visão. Toque neles com a ponta do dedo ou use gestos de pinça!
            </p>
            <button
              onClick={startGame}
              className="px-5 py-2.5 rounded-xl bg-[#E95420] hover:brightness-110 active:scale-95 text-white font-medium text-xs flex items-center gap-2 shadow-lg shadow-[#E95420]/30 cursor-pointer"
            >
              <Play className="w-4 h-4" />
              <span>{score > 0 ? 'Jogar Novamente' : 'Iniciar Desafio MR'}</span>
            </button>
          </div>
        )}

        {isPlaying && (
          <div className="w-full h-full relative">
            <div className="absolute top-2 left-2 text-[10px] text-emerald-400 bg-black/50 px-2 py-0.5 rounded border border-emerald-500/30">
              Toque nos alvos flutuando sobre a câmera
            </div>

            {targets.map((tgt) => (
              <button
                key={tgt.id}
                onClick={() => hitTarget(tgt.id, tgt.points)}
                style={{
                  left: `${tgt.x}%`,
                  top: `${tgt.y}%`,
                  width: `${tgt.size}px`,
                  height: `${tgt.size}px`,
                }}
                className="absolute -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-cyan-400 bg-cyan-500/30 hover:bg-cyan-400/60 active:scale-125 transition-all flex items-center justify-center shadow-lg shadow-cyan-400/50 cursor-pointer animate-pulse"
              >
                <Crosshair className="w-5 h-5 text-white" />
              </button>
            ))}
          </div>
        )}
      </div>

      <div className="text-[10px] text-neutral-400 text-center">
        💡 Os alvos flutuam sobre a imagem real do seu cômodo capturada pela câmera.
      </div>
    </div>
  );
};
