import React, { useState } from 'react';
import { Terminal as TermIcon, Check, Copy } from 'lucide-react';
import { handTrackingSystem } from '../../HandTrackingSystem/HandTrackingSystem';

export const TerminalContent: React.FC = () => {
  const [history, setHistory] = useState<Array<{ cmd: string; output: string }>>([
    {
      cmd: 'neofetch',
      output: `         _nnnn_          ubunturm@android-mr
        dGGGGMMb         -------------------
       @p~qp~~qMb        OS: UbuntuRM v1.0 (Mixed Reality Edition)
       M|@||@) M|        Kernel: Linux 6.1-android-mr
       @,----.JM|        Platform: Android Camera Spatial Interface
      JS^\\__/  qKL       Shell: bash 5.2-mr
     dZP        qKRb     Architecture: ARM64 + Vision Hand Tracking
    dZP          qKKb    Compositor: Wayland MR Transparent Glass
   fZP            SMMb   Status: Real Camera Pipeline Running
   HZM            MMMM
   FqM            MMMM
 __| ".        |\\dS"qML
 |    \`-._     \`._/ \\ \\
  \\____.-'         \\_\\
`,
    },
  ]);
  const [inputVal, setInputVal] = useState('');

  const handleCommand = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanCmd = inputVal.trim();
    if (!cleanCmd) return;

    let out = '';
    const lower = cleanCmd.toLowerCase();

    if (lower === 'help') {
      out = `Comandos disponíveis no UbuntuRM:
- neofetch      : Informações do sistema Ubuntu Realidade Mista
- camera        : Telemetria do stream de vídeo da câmera real
- handtrack     : Teste e status do HandTrackingSystem
- sensors       : Leitura de giroscópio, taxa de quadros e latência
- uname -a      : Dados do kernel Linux MR
- ls            : Listar diretórios virtuais
- clear         : Limpar terminal`;
    } else if (lower === 'clear') {
      setHistory([]);
      setInputVal('');
      return;
    } else if (lower === 'camera') {
      out = `[CAMERA SUBSYSTEM]
- Video Backend: WebRTC / getUserMedia API
- Target Display: Fullscreen Real Environment Passthrough
- Mode: Passthrough com Latência Ultrabaixa
- Status: OPERATIONAL`;
    } else if (lower === 'handtrack') {
      out = `[HAND TRACKING SUBSYSTEM]
- Engine: HandTrackingSystem v1.0
- Landmark Slots: 21 Keypoints (Palma, Polegar, Indicador, Médio, Anelar, Mínimo)
- Gestos Suportados: Pinch/Tap, Mão Fechada (Grab), Palma Aberta, Apontar
- Status: Pronto para pipeline de visão computacional`;
      // Trigger a simulated gesture demonstration
      handTrackingSystem.updateInteractivePointer(0.5, 0.5, false);
      setTimeout(() => handTrackingSystem.clearInteractivePointer(), 3000);
    } else if (lower === 'sensors') {
      out = `Taxa de quadros: 60 FPS | Latência: ~10ms | Modo: Paisagem | Aceleração: GPU Ativa`;
    } else if (lower === 'uname -a') {
      out = `Linux ubunturm 6.1.0-android-mr #1 SMP PREEMPT_DYNAMIC aarch64 GNU/Linux`;
    } else if (lower === 'ls') {
      out = `Apps/  Documentos/  Downloads/  Imagens_MR/  Jogos/  Scripts/`;
    } else {
      out = `bash: comando não encontrado: ${cleanCmd}. Digite 'help' para ajuda.`;
    }

    setHistory((prev) => [...prev, { cmd: cleanCmd, output: out }]);
    setInputVal('');
  };

  return (
    <div className="flex flex-col h-full bg-[#120f18]/80 backdrop-blur-md rounded-b-xl text-neutral-200 font-mono text-xs overflow-hidden">
      <div className="p-3 bg-black/40 border-b border-white/10 flex items-center justify-between text-[11px] text-neutral-400">
        <span className="flex items-center gap-1.5 text-white">
          <TermIcon className="w-3.5 h-3.5 text-[#E95420]" />
          Terminal Bash MR - ubunturm@android
        </span>
        <span className="text-[10px] text-neutral-500">Ctrl+L para limpar</span>
      </div>

      <div className="flex-1 p-3 overflow-y-auto space-y-2 select-text">
        <p className="text-neutral-400 text-[11px]">
          UbuntuRM Terminal [Versão 1.0 Realidade Mista] - Digite <span className="text-[#E95420]">help</span> para listar comandos.
        </p>

        {history.map((item, idx) => (
          <div key={idx} className="space-y-1">
            <div className="flex items-center gap-1.5 text-emerald-400">
              <span className="text-[#E95420]">ubunturm@android-mr:~$</span>
              <span className="text-white font-semibold">{item.cmd}</span>
            </div>
            <pre className="text-neutral-300 whitespace-pre-wrap leading-relaxed text-[11px] font-mono bg-black/25 p-2 rounded">
              {item.output}
            </pre>
          </div>
        ))}
      </div>

      <form onSubmit={handleCommand} className="p-2.5 bg-black/50 border-t border-white/10 flex items-center gap-2">
        <span className="text-[#E95420] font-bold">ubunturm@android-mr:~$</span>
        <input
          type="text"
          value={inputVal}
          onChange={(e) => setInputVal(e.target.value)}
          placeholder="Digite um comando (ex: help, camera, handtrack)..."
          className="flex-1 bg-transparent text-white focus:outline-none text-xs"
          autoFocus
        />
        <button
          type="submit"
          className="px-2.5 py-1 rounded bg-[#E95420]/30 hover:bg-[#E95420]/50 text-white text-[11px] border border-[#E95420]/50"
        >
          Executar
        </button>
      </form>
    </div>
  );
};
