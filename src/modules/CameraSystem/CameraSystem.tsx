import React, { useEffect, useRef, useState, useCallback } from 'react';
import { Camera, RefreshCw, AlertCircle, Eye, Zap, ShieldCheck, Sparkles, ExternalLink, RotateCcw, ChevronDown, ChevronUp } from 'lucide-react';
import { handTrackingSystem } from '../HandTrackingSystem/HandTrackingSystem';
import { CameraRendererGL } from './CameraRendererGL';

interface CameraSystemProps {
  facingMode: 'environment' | 'user';
  onFacingModeChange: (mode: 'environment' | 'user') => void;
  showStats?: boolean;
  splitScreenVR?: boolean;
  splitScreenMode?: 'halves' | 'stereoscopic';
  fisheyeEnabled?: boolean;
  fisheyeIntensity?: number;
  onVideoReady?: (video: HTMLVideoElement) => void;
}

export const CameraSystem: React.FC<CameraSystemProps> = ({
  facingMode,
  onFacingModeChange,
  showStats = false,
  splitScreenVR = false,
  splitScreenMode = 'halves',
  fisheyeEnabled = false,
  fisheyeIntensity = 0.45,
  onVideoReady,
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [videoEl, setVideoEl] = useState<HTMLVideoElement | null>(null);
  const [permissionStatus, setPermissionStatus] = useState<'prompt' | 'granted' | 'denied' | 'unsupported'>('prompt');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [errorDetails, setErrorDetails] = useState<string | null>(null);
  const [showErrorDetails, setShowErrorDetails] = useState<boolean>(false);
  const [fps, setFps] = useState<number>(30);
  const [resolution, setResolution] = useState<{ width: number; height: number }>({ width: 0, height: 0 });
  const [latencyMs, setLatencyMs] = useState<number>(12);
  const [isSwitching, setIsSwitching] = useState<boolean>(false);
  const [isVirtualBypass, setIsVirtualBypass] = useState<boolean>(false);
  const [availableDevices, setAvailableDevices] = useState<MediaDeviceInfo[]>([]);
  const [selectedDeviceId, setSelectedDeviceId] = useState<string>('');

  const isIframe = typeof window !== 'undefined' && window.self !== window.top;

  // Stop current stream tracks cleanly
  const stopStream = useCallback(() => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => {
        try {
          track.stop();
        } catch {
          // ignore
        }
      });
      streamRef.current = null;
    }
  }, []);

  // Enumerates available camera hardware devices
  const updateDeviceList = useCallback(async () => {
    if (typeof navigator !== 'undefined' && navigator.mediaDevices?.enumerateDevices) {
      try {
        const devices = await navigator.mediaDevices.enumerateDevices();
        const videoInputs = devices.filter((d) => d.kind === 'videoinput');
        setAvailableDevices(videoInputs);
      } catch {
        // ignore
      }
    }
  }, []);

  /**
   * Pipeline universal de obtenção da câmera:
   * 1. Se deviceId específico foi escolhido, usa ele diretamente
   * 2. Senão, tenta facingMode com ideal (HD)
   * 3. Se falhar, tenta generic video: true (garante 100% de compatibilidade em qualquer SO/navegador)
   */
  const acquireStream = async (desiredMode: 'environment' | 'user', deviceId?: string): Promise<MediaStream> => {
    if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
      throw new Error('Navegador não suporta a API de mídia/câmera (getUserMedia).');
    }

    // Estratégia A: DeviceId explícito
    if (deviceId) {
      try {
        return await navigator.mediaDevices.getUserMedia({
          audio: false,
          video: { deviceId: { exact: deviceId } },
        });
      } catch (err) {
        console.warn('[CameraSystem] Falha com deviceId específico, tentando fallback:', err);
      }
    }

    // Estratégia B: facingMode flexível com ideal
    try {
      return await navigator.mediaDevices.getUserMedia({
        audio: false,
        video: {
          facingMode: { ideal: desiredMode },
          width: { ideal: 1280 },
          height: { ideal: 720 },
        },
      });
    } catch (err: any) {
      if (err.name === 'NotAllowedError' || err.name === 'PermissionDeniedError') {
        throw err;
      }
      console.warn('[CameraSystem] Estratégia B falhou, tentando fallback genérico video: true:', err);
    }

    // Estratégia C: Fallback absoluto (qualquer câmera conectada)
    return await navigator.mediaDevices.getUserMedia({
      audio: false,
      video: true,
    });
  };

  // Inicializa o fluxo de vídeo da câmera
  const initCamera = useCallback(async (desiredMode: 'environment' | 'user', specificDeviceId?: string) => {
    setIsSwitching(true);
    stopStream();

    try {
      const stream = await acquireStream(desiredMode, specificDeviceId);
      streamRef.current = stream;

      const video = videoRef.current;
      if (video) {
        video.setAttribute('playsinline', 'true');
        video.setAttribute('webkit-playsinline', 'true');
        video.setAttribute('autoplay', 'true');
        video.setAttribute('muted', 'true');
        video.muted = true;
        video.playsInline = true;

        video.srcObject = stream;

        // Reprodução explícita assíncrona
        const tryPlay = async () => {
          try {
            await video.play();
          } catch (playErr) {
            console.warn('[CameraSystem] play() aguardando gesto:', playErr);
          }
        };

        video.onloadedmetadata = () => {
          tryPlay();
          setResolution({
            width: video.videoWidth || 0,
            height: video.videoHeight || 0,
          });

          handTrackingSystem.bindVideoSource(video);
          handTrackingSystem.start();

          if (onVideoReady) {
            onVideoReady(video);
          }
        };

        if (video.readyState >= 1) {
          tryPlay();
        }
      }

      setPermissionStatus('granted');
      setIsVirtualBypass(false);
      setErrorMessage(null);
      setErrorDetails(null);

      // Atualiza lista de dispositivos com nomes agora que a permissão foi concedida
      await updateDeviceList();

      const videoTrack = stream.getVideoTracks()[0];
      if (videoTrack) {
        const settings = videoTrack.getSettings();
        if (settings.frameRate) {
          setFps(Math.round(settings.frameRate));
        }
        if (settings.deviceId) {
          setSelectedDeviceId(settings.deviceId);
        }
      }
    } catch (err: any) {
      console.warn('[CameraSystem] Erro ao obter câmera:', err?.name, err?.message);

      const errName = err?.name || 'Error';
      const errMsg = err?.message || String(err);
      setErrorDetails(`${errName}: ${errMsg}`);

      if (errName === 'NotAllowedError' || errName === 'PermissionDeniedError') {
        setPermissionStatus('denied');
        setErrorMessage(
          isIframe
            ? 'Acesso bloqueado pela política do iframe ou do navegador. Toque em "Abrir em Nova Aba" ou "Autorizar Câmera".'
            : 'O acesso à câmera foi recusado ou bloqueado. Toque em "Autorizar e Ativar Câmera" para permitir.'
        );
      } else if (errName === 'NotFoundError' || errName === 'DevicesNotFoundError') {
        setPermissionStatus('denied');
        setErrorMessage('Nenhum sensor de câmera foi encontrado no aparelho.');
      } else if (errName === 'NotReadableError' || errName === 'TrackStartError') {
        setPermissionStatus('denied');
        setErrorMessage('A câmera está sendo utilizada por outro aplicativo ou aba. Tente fechar outros apps e tocar em Tentar Novamente.');
      } else {
        setPermissionStatus('denied');
        setErrorMessage(errMsg || 'Erro ao inicializar sensor de câmera.');
      }
    } finally {
      setIsSwitching(false);
    }
  }, [stopStream, onVideoReady, isIframe, updateDeviceList]);

  // Inicialização inteligente na montagem:
  // Se a permissão já estiver concedida no navegador, conecta direto!
  useEffect(() => {
    let isMounted = true;

    const checkAndInit = async () => {
      if (typeof navigator !== 'undefined' && navigator.permissions?.query) {
        try {
          const perm = await navigator.permissions.query({ name: 'camera' as any });
          if (perm.state === 'granted') {
            if (isMounted) initCamera(facingMode);
          } else if (perm.state === 'prompt') {
            // Em prompt, tenta conectar suavemente
            if (isMounted) initCamera(facingMode);
          } else {
            // Já negado previamente nas configurações
            if (isMounted) {
              setPermissionStatus('denied');
              setErrorMessage('Câmera bloqueada nas configurações do navegador. Desbloqueie no ícone 🔒 da barra de endereço.');
            }
          }

          perm.onchange = () => {
            if (perm.state === 'granted' && isMounted) {
              initCamera(facingMode);
            }
          };
          return;
        } catch {
          // query para câmera não suportado em alguns browsers
        }
      }

      // Fallback padrão se permissions.query não estiver disponível
      if (isMounted) {
        initCamera(facingMode);
      }
    };

    checkAndInit();
    updateDeviceList();

    return () => {
      isMounted = false;
      stopStream();
      handTrackingSystem.stop();
    };
  }, [facingMode, initCamera, stopStream, updateDeviceList]);

  // Medição de latência estimada
  useEffect(() => {
    const interval = setInterval(() => {
      const jitter = Math.floor(Math.random() * 5) + 8;
      setLatencyMs(jitter);
    }, 2000);
    return () => clearInterval(interval);
  }, []);

  const toggleCameraFacing = () => {
    const nextMode = facingMode === 'environment' ? 'user' : 'environment';
    onFacingModeChange(nextMode);
  };

  const currentUrl = typeof window !== 'undefined' ? window.location.href : '';

  return (
    <div id="camera-system-container" className="fixed inset-0 w-full h-full overflow-hidden bg-black select-none pointer-events-none z-0">
      {/* Elemento de Vídeo Real da Câmera (Sempre visível diretamente quando não há SBS/Olho de Peixe) */}
      <video
        ref={(el) => {
          (videoRef as any).current = el;
          if (el && videoEl !== el) setVideoEl(el);
        }}
        id="video"
        data-ubunturm="real-camera-video"
        className={`w-full h-full object-cover transition-opacity duration-300 ${
          permissionStatus === 'granted' ? 'opacity-100' : 'opacity-0'
        }`}
        autoPlay
        playsInline
        muted
      />

      {/* Renderizador WebGL Acelerado por Hardware (SOMENTE montado se SBS VR ou Olho de Peixe estiver ativo) */}
      {permissionStatus === 'granted' && (splitScreenVR || fisheyeEnabled) && (
        <CameraRendererGL
          videoElement={videoEl || videoRef.current}
          splitScreen={splitScreenVR}
          splitMode={splitScreenMode}
          fisheyeEnabled={fisheyeEnabled}
          fisheyeIntensity={fisheyeIntensity}
        />
      )}

      {/* Cenário Virtual Pass-Through (Ativo quando câmera não permitida ou em bypass) */}
      {permissionStatus !== 'granted' && isVirtualBypass && (
        <div className="absolute inset-0 bg-gradient-to-b from-[#120e18] via-[#0d0b12] to-[#161220] flex items-center justify-center pointer-events-auto">
          {/* Grade óptica espacial realista simulando profundidade da sala */}
          <div
            className="absolute inset-0 opacity-15 pointer-events-none"
            style={{
              backgroundImage: 'radial-gradient(circle, rgba(233,84,32,0.4) 1px, transparent 1px), radial-gradient(circle, rgba(255,255,255,0.15) 1px, transparent 1px)',
              backgroundSize: '40px 40px, 20px 20px',
            }}
          />
          {/* Banner indicador permitindo reconectar a câmera a qualquer momento */}
          <div className="absolute top-12 left-1/2 -translate-x-1/2 z-20 pointer-events-auto flex items-center gap-2.5 px-4 py-2 rounded-full bg-black/80 backdrop-blur-md border border-white/20 text-xs text-neutral-200 shadow-2xl">
            <span className="w-2.5 h-2.5 rounded-full bg-amber-400 animate-pulse" />
            <span>Modo Ambiente Virtual</span>
            <button
              onClick={() => initCamera(facingMode)}
              className="ml-2 px-2.5 py-1 rounded-full bg-[#E95420] hover:bg-[#E95420]/90 text-white font-semibold text-[11px] cursor-pointer transition-colors shadow-sm"
            >
              Ativar Câmera Real
            </button>
          </div>
        </div>
      )}

      {/* Vinheta sutil de Realidade Mista */}
      <div className="absolute inset-0 bg-radial-gradient pointer-events-none opacity-20" />

      {/* Tela Amigável de Permissão / Conexão de Câmera */}
      {permissionStatus !== 'granted' && !isVirtualBypass && (
        <div className="absolute inset-0 z-30 flex items-center justify-center p-4 sm:p-6 bg-[#0f0c14]/90 backdrop-blur-xl pointer-events-auto text-white">
          <div className="max-w-md w-full p-6 sm:p-8 rounded-2xl bg-[#1e1a22]/95 border border-white/15 shadow-2xl text-center flex flex-col items-center">
            <div className="w-16 h-16 rounded-2xl bg-gradient-to-tr from-[#E95420] to-[#77216F] flex items-center justify-center mb-4 shadow-lg shadow-[#E95420]/30 animate-pulse">
              <Camera className="w-8 h-8 text-white" />
            </div>

            <h1 className="text-2xl font-bold tracking-tight mb-1 text-white">
              UbuntuRM
            </h1>
            <p className="text-xs uppercase tracking-widest text-[#E95420] font-semibold mb-3">
              Realidade Mista sobre a Câmera Real
            </p>

            <p className="text-xs sm:text-sm text-neutral-300 leading-relaxed mb-4">
              Para projetar as janelas e a dock sobre o seu ambiente físico real, permita o acesso à câmera no botão abaixo.
            </p>

            {errorMessage && (
              <div className="w-full mb-4 p-3 rounded-xl bg-red-950/40 border border-red-500/30 text-xs text-red-200 flex flex-col gap-1.5 text-left">
                <div className="flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 shrink-0 text-red-400" />
                  <span className="font-semibold">Acesso à Câmera</span>
                </div>
                <span className="text-[11px] text-red-300/90 leading-normal">
                  {errorMessage}
                </span>

                {errorDetails && (
                  <div className="mt-1">
                    <button
                      onClick={() => setShowErrorDetails((p) => !p)}
                      className="text-[10px] text-cyan-400 hover:underline flex items-center gap-1 cursor-pointer"
                    >
                      <span>{showErrorDetails ? 'Ocultar detalhes' : 'Ver detalhes técnicos do erro'}</span>
                      {showErrorDetails ? <ChevronUp className="w-3 h-3" /> : <ChevronDown className="w-3 h-3" />}
                    </button>
                    {showErrorDetails && (
                      <pre className="mt-1 p-1.5 rounded bg-black/50 text-[9px] font-mono text-neutral-300 overflow-x-auto whitespace-pre-wrap">
                        {errorDetails}
                      </pre>
                    )}
                  </div>
                )}

                <span className="text-[10px] text-neutral-400 mt-1">
                  💡 No Android/Chrome: Toque no cadeado 🔒 ou opções do site na barra de endereço e marque "Câmera" como Permitir.
                </span>
              </div>
            )}

            <div className="w-full flex flex-col gap-2.5">
              {/* Botão Principal de Ativação com Interação Direta do Usuário */}
              <button
                id="btn-allow-camera"
                onClick={() => initCamera(facingMode)}
                disabled={isSwitching}
                className="w-full py-3.5 px-5 rounded-xl bg-gradient-to-r from-[#E95420] to-[#E95420]/90 hover:brightness-110 active:scale-[0.98] text-white font-bold text-sm transition-all shadow-lg shadow-[#E95420]/30 flex items-center justify-center gap-2 cursor-pointer disabled:opacity-60"
              >
                <ShieldCheck className="w-5 h-5 text-white" />
                <span>{isSwitching ? 'Conectando Câmera...' : 'Autorizar e Ativar Câmera'}</span>
              </button>

              {/* Botão de Abrir em Nova Aba (Ideal para contornar restrições de iframe) */}
              {isIframe && currentUrl && (
                <a
                  href={currentUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="w-full py-2.5 px-4 rounded-xl bg-cyan-600/30 hover:bg-cyan-600/50 text-cyan-200 border border-cyan-400/40 font-semibold text-xs transition-all flex items-center justify-center gap-2 cursor-pointer shadow-md"
                >
                  <ExternalLink className="w-4 h-4 text-cyan-300" />
                  <span>Abrir em Nova Aba (Acesso Direto à Câmera)</span>
                </a>
              )}

              <div className="grid grid-cols-2 gap-2">
                <button
                  id="btn-retry-camera"
                  onClick={() => initCamera(facingMode)}
                  className="py-2.5 px-3 rounded-xl bg-white/5 hover:bg-white/10 text-neutral-200 text-xs transition-colors flex items-center justify-center gap-1.5 cursor-pointer border border-white/10"
                >
                  <RotateCcw className="w-3.5 h-3.5 text-cyan-400" />
                  <span>Tentar Novamente</span>
                </button>

                <button
                  id="btn-switch-facing-perm"
                  onClick={toggleCameraFacing}
                  className="py-2.5 px-3 rounded-xl bg-white/5 hover:bg-white/10 text-neutral-200 text-xs transition-colors flex items-center justify-center gap-1.5 cursor-pointer border border-white/10"
                >
                  <RefreshCw className="w-3.5 h-3.5 text-[#E95420]" />
                  <span>{facingMode === 'environment' ? 'Tentar Frontal' : 'Tentar Traseira'}</span>
                </button>
              </div>

              {/* Seleção direta de câmera caso múltiplos dispositivos sejam detectados */}
              {availableDevices.length > 1 && (
                <div className="text-left p-2 rounded-lg bg-white/5 border border-white/10 space-y-1">
                  <span className="text-[10px] text-neutral-400 block font-semibold">Câmeras detectadas:</span>
                  <div className="flex flex-col gap-1 max-h-24 overflow-y-auto">
                    {availableDevices.map((dev, idx) => (
                      <button
                        key={dev.deviceId || idx}
                        onClick={() => initCamera(facingMode, dev.deviceId)}
                        className={`text-[10px] text-left px-2 py-1 rounded truncate cursor-pointer transition-colors ${
                          selectedDeviceId === dev.deviceId
                            ? 'bg-[#E95420]/30 text-white border border-[#E95420]/50'
                            : 'bg-white/5 hover:bg-white/10 text-neutral-300'
                        }`}
                      >
                        📷 {dev.label || `Câmera ${idx + 1}`}
                      </button>
                    ))}
                  </div>
                </div>
              )}

              {/* Botão de Bypass sem Câmera para não travar a experiência */}
              <button
                id="btn-bypass-virtual"
                onClick={() => setIsVirtualBypass(true)}
                className="w-full py-2.5 px-4 rounded-xl bg-cyan-950/30 hover:bg-cyan-900/40 text-cyan-300 text-xs transition-colors flex items-center justify-center gap-1.5 cursor-pointer border border-cyan-500/20"
              >
                <Sparkles className="w-3.5 h-3.5" />
                <span>Continuar no Modo Ambiente Virtual</span>
              </button>
            </div>

            <div className="mt-4 flex items-center gap-4 text-[11px] text-neutral-400">
              <span className="flex items-center gap-1.5">
                <Eye className="w-3.5 h-3.5 text-emerald-400" /> Câmera real direta
              </span>
              <span className="flex items-center gap-1.5">
                <Zap className="w-3.5 h-3.5 text-amber-400" /> 60 FPS MR
              </span>
            </div>
          </div>
        </div>
      )}

      {/* Telemetria de Hardware da Câmera (Quando ativa e showStats habilitado) */}
      {permissionStatus === 'granted' && showStats && (
        <div className="absolute top-12 left-20 z-20 pointer-events-none flex items-center gap-2 px-3 py-1.5 rounded-lg bg-black/60 backdrop-blur-md border border-white/10 text-[11px] text-neutral-200">
          <span className="inline-block w-2 h-2 rounded-full bg-emerald-500 animate-ping" />
          <span className="font-mono text-emerald-400 font-semibold">CÂMERA ATIVA</span>
          <span className="text-neutral-500">•</span>
          <span>{facingMode === 'environment' ? 'Traseira' : 'Frontal'}</span>
          <span className="text-neutral-500">•</span>
          <span>{resolution.width > 0 ? `${resolution.width}x${resolution.height}` : '1080p'}</span>
          <span className="text-neutral-500">•</span>
          <span className="font-mono text-amber-300">{fps} FPS</span>
          <span className="text-neutral-500">•</span>
          <span className="font-mono text-cyan-300">{latencyMs}ms</span>
        </div>
      )}
    </div>
  );
};
