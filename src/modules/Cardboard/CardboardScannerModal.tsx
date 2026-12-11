import React, { useState, useEffect, useRef } from 'react';
import {
  QrCode,
  CheckCircle2,
  AlertTriangle,
  Upload,
  Glasses,
  X,
  Sparkles,
  RefreshCw,
  ExternalLink,
  Eye,
  Sliders,
  Maximize2,
  Layers,
} from 'lucide-react';
import { CardboardProfile, CARDBOARD_PRESETS, parseCardboardQR } from './CardboardSystem';
import { qrScannerService } from './QRScannerService';
import { soundEffects } from '../AudioSystem/soundEffects';

interface CardboardScannerModalProps {
  isOpen: boolean;
  onClose: () => void;
  videoElement: HTMLVideoElement | null;
  fisheyeEnabled: boolean;
  onRemoveFisheye: (profile?: CardboardProfile) => void;
  onToggleFisheye: () => void;
  splitScreenVR: boolean;
  onToggleSplitScreen: () => void;
  currentProfile: CardboardProfile | null;
}

export const CardboardScannerModal: React.FC<CardboardScannerModalProps> = ({
  isOpen,
  onClose,
  videoElement,
  fisheyeEnabled,
  onRemoveFisheye,
  onToggleFisheye,
  splitScreenVR,
  onToggleSplitScreen,
  currentProfile,
}) => {
  const [isScanningLive, setIsScanningLive] = useState<boolean>(true);
  const [scanStatus, setScanStatus] = useState<string>('Aponte a câmera para o QR Code do Google Cardboard');
  const [detectedProfile, setDetectedProfile] = useState<CardboardProfile | null>(currentProfile);
  const [successAnimation, setSuccessAnimation] = useState<boolean>(false);
  const [manualInput, setManualInput] = useState<string>('');
  const [activeTab, setActiveTab] = useState<'camera' | 'presets' | 'upload'>('camera');
  const [previewPresetId, setPreviewPresetId] = useState<string>('cardboard_v2');

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const animFrameRef = useRef<number | null>(null);

  // Synchronize initial profile
  useEffect(() => {
    if (currentProfile) {
      setDetectedProfile(currentProfile);
    }
  }, [currentProfile]);

  // Live QR Code scanning loop from camera video stream
  useEffect(() => {
    if (!isOpen || !isScanningLive || !videoElement || activeTab !== 'camera') {
      if (animFrameRef.current) cancelAnimationFrame(animFrameRef.current);
      return;
    }

    let scanThrottle = 0;

    const loop = () => {
      scanThrottle++;
      // Scan every 3 frames (~20 times per second) for peak performance
      if (scanThrottle % 3 === 0 && videoElement.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA) {
        const result = qrScannerService.scanVideoFrame(videoElement);
        if (result && result.data) {
          const profile = parseCardboardQR(result.data, 'scanned_qr');
          if (profile) {
            handleProfileDecoded(profile);
            return;
          }
        }
      }
      animFrameRef.current = requestAnimationFrame(loop);
    };

    animFrameRef.current = requestAnimationFrame(loop);

    return () => {
      if (animFrameRef.current) cancelAnimationFrame(animFrameRef.current);
    };
  }, [isOpen, isScanningLive, videoElement, activeTab]);

  const handleProfileDecoded = (profile: CardboardProfile) => {
    setDetectedProfile(profile);
    setSuccessAnimation(true);
    setScanStatus(`QR Code Reconhecido: ${profile.vendor} - ${profile.model}`);

    // Play feedback
    soundEffects.playCardboardScan();
    if (typeof navigator !== 'undefined' && navigator.vibrate) {
      navigator.vibrate([40, 70, 40]);
    }

    // REMOVE THE FISHEYE EFFECT as requested!
    onRemoveFisheye(profile);

    setTimeout(() => {
      setSuccessAnimation(false);
    }, 4000);
  };

  const handleFileUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    const img = new Image();
    img.onload = () => {
      const result = qrScannerService.scanImage(img);
      if (result && result.data) {
        const profile = parseCardboardQR(result.data, 'file_upload');
        if (profile) {
          handleProfileDecoded(profile);
        } else {
          setScanStatus('QR code lido, mas não contém parâmetros válidos do Google Cardboard.');
        }
      } else {
        setScanStatus('Nenhum QR code detectado na imagem. Tente uma foto mais nítida.');
      }
    };
    img.src = URL.createObjectURL(file);
  };

  const handleApplyPreset = (preset: typeof CARDBOARD_PRESETS[0]) => {
    handleProfileDecoded(preset.profile);
  };

  const handleManualApply = () => {
    if (!manualInput.trim()) return;
    const profile = parseCardboardQR(manualInput, 'scanned_qr');
    if (profile) {
      handleProfileDecoded(profile);
    } else {
      setScanStatus('Formato de URL não reconhecido. Use: http://google.com/cardboard/cfg?p=...');
    }
  };

  if (!isOpen) return null;

  return (
    <div
      id="cardboard-scanner-modal"
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/80 backdrop-blur-md text-white select-none pointer-events-auto"
    >
      <div className="relative w-full max-w-lg rounded-2xl bg-[#1a1622]/95 border border-white/20 shadow-2xl flex flex-col max-h-[90vh] overflow-hidden">
        {/* Header */}
        <div className="p-4 border-b border-white/10 flex items-center justify-between bg-white/5">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-lg bg-gradient-to-tr from-[#E95420] to-[#77216F] flex items-center justify-center text-white shadow-md">
              <Glasses className="w-4 h-4" />
            </div>
            <div>
              <h2 className="text-sm font-bold text-white flex items-center gap-1.5">
                Escaneador de QR Code Google Cardboard
              </h2>
              <p className="text-[11px] text-neutral-400">
                Lê o perfil óptico e remove o efeito olho de peixe da câmera
              </p>
            </div>
          </div>
          <button
            onClick={onClose}
            className="p-1.5 rounded-lg hover:bg-white/10 text-neutral-400 hover:text-white transition-colors cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Navigation Tabs */}
        <div className="flex border-b border-white/10 bg-black/30 text-xs">
          <button
            onClick={() => setActiveTab('camera')}
            className={`flex-1 py-2.5 px-3 flex items-center justify-center gap-1.5 font-medium transition-colors cursor-pointer ${
              activeTab === 'camera'
                ? 'text-[#E95420] border-b-2 border-[#E95420] bg-white/5'
                : 'text-neutral-400 hover:text-white'
            }`}
          >
            <QrCode className="w-3.5 h-3.5" />
            <span>Escanear Câmera</span>
          </button>
          <button
            onClick={() => setActiveTab('presets')}
            className={`flex-1 py-2.5 px-3 flex items-center justify-center gap-1.5 font-medium transition-colors cursor-pointer ${
              activeTab === 'presets'
                ? 'text-[#E95420] border-b-2 border-[#E95420] bg-white/5'
                : 'text-neutral-400 hover:text-white'
            }`}
          >
            <Glasses className="w-3.5 h-3.5" />
            <span>Perfis Oficiais</span>
          </button>
          <button
            onClick={() => setActiveTab('upload')}
            className={`flex-1 py-2.5 px-3 flex items-center justify-center gap-1.5 font-medium transition-colors cursor-pointer ${
              activeTab === 'upload'
                ? 'text-[#E95420] border-b-2 border-[#E95420] bg-white/5'
                : 'text-neutral-400 hover:text-white'
            }`}
          >
            <Upload className="w-3.5 h-3.5" />
            <span>Enviar Imagem</span>
          </button>
        </div>

        {/* Body Content */}
        <div className="p-4 overflow-y-auto space-y-4">
          {/* Status banner */}
          <div
            className={`p-3 rounded-xl border text-xs flex items-center justify-between transition-all ${
              !fisheyeEnabled
                ? 'bg-emerald-950/40 border-emerald-500/40 text-emerald-200'
                : 'bg-amber-950/40 border-amber-500/40 text-amber-200'
            }`}
          >
            <div className="flex items-center gap-2">
              {!fisheyeEnabled ? (
                <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
              ) : (
                <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" />
              )}
              <span>
                {!fisheyeEnabled
                  ? 'Efeito Olho de Peixe: REMOVIDO (Calibrado para Lentes VR)'
                  : 'Efeito Olho de Peixe: ATIVO na câmera'}
              </span>
            </div>

            <button
              onClick={onToggleFisheye}
              className="text-[10px] px-2 py-1 rounded bg-white/10 hover:bg-white/20 text-white font-mono cursor-pointer transition-colors"
            >
              {!fisheyeEnabled ? 'Reativar Olho de Peixe' : 'Remover Manualmente'}
            </button>
          </div>

          {/* TAB 1: Live Camera Viewfinder */}
          {activeTab === 'camera' && (
            <div className="space-y-3">
              <div className="relative aspect-video w-full rounded-xl overflow-hidden bg-black/60 border border-white/10 flex items-center justify-center">
                {/* Visual scanner target box */}
                <div className="relative w-48 h-48 border-2 border-dashed border-cyan-400/70 rounded-xl flex items-center justify-center">
                  <div className="absolute -top-2 -left-2 w-4 h-4 border-t-2 border-l-2 border-cyan-400" />
                  <div className="absolute -top-2 -right-2 w-4 h-4 border-t-2 border-r-2 border-cyan-400" />
                  <div className="absolute -bottom-2 -left-2 w-4 h-4 border-b-2 border-l-2 border-cyan-400" />
                  <div className="absolute -bottom-2 -right-2 w-4 h-4 border-b-2 border-r-2 border-cyan-400" />

                  {/* Scanning sweep laser */}
                  <div className="absolute inset-x-2 h-0.5 bg-gradient-to-r from-transparent via-[#E95420] to-transparent shadow-[0_0_8px_#E95420] animate-bounce" />

                  <div className="text-center p-2 text-[10px] text-neutral-400 pointer-events-none">
                    <QrCode className="w-8 h-8 text-cyan-400/40 mx-auto mb-1 animate-pulse" />
                    <span>Enquadre o QR Code do Cardboard</span>
                  </div>
                </div>

                {/* Success Overlay Flash */}
                {successAnimation && (
                  <div className="absolute inset-0 bg-emerald-500/25 backdrop-blur-sm flex flex-col items-center justify-center text-white animate-fade-in">
                    <CheckCircle2 className="w-12 h-12 text-emerald-300 mb-2 drop-shadow-md" />
                    <span className="font-bold text-sm text-emerald-100">QR Code Reconhecido!</span>
                    <span className="text-xs text-emerald-200">Efeito Olho de Peixe Removido</span>
                  </div>
                )}
              </div>

              <p className="text-center text-xs text-neutral-300">
                {scanStatus}
              </p>
            </div>
          )}

          {/* TAB 2: Official Presets */}
          {activeTab === 'presets' && (
            <div className="space-y-3">
              <p className="text-xs text-neutral-300 leading-relaxed">
                Não tem um óculos Cardboard impresso por perto? Escolha um perfil oficial abaixo para aplicar instantaneamente a calibração óptica e remover o efeito olho de peixe:
              </p>

              <div className="grid grid-cols-1 gap-2">
                {CARDBOARD_PRESETS.map((preset) => {
                  const isSelected = detectedProfile?.model === preset.profile.model;
                  return (
                    <div
                      key={preset.id}
                      className={`p-3 rounded-xl border transition-all flex items-center justify-between ${
                        isSelected
                          ? 'bg-gradient-to-r from-[#E95420]/20 to-purple-900/20 border-[#E95420]'
                          : 'bg-white/5 border-white/10 hover:bg-white/10'
                      }`}
                    >
                      <div className="space-y-1">
                        <div className="flex items-center gap-2">
                          <span className="font-semibold text-xs text-white">{preset.name}</span>
                          {isSelected && (
                            <span className="text-[9px] px-1.5 py-0.5 rounded bg-emerald-500/30 text-emerald-300 font-mono">
                              CALIBRADO
                            </span>
                          )}
                        </div>
                        <div className="flex items-center gap-3 text-[10px] text-neutral-400 font-mono">
                          <span>IPD: {preset.profile.interLensDistanceMm}mm</span>
                          <span>Foco: {preset.profile.screenToLensDistanceMm}mm</span>
                          <span>k1: {preset.profile.distortionK1}</span>
                        </div>
                      </div>

                      <button
                        onClick={() => handleApplyPreset(preset)}
                        className="py-1.5 px-3 rounded-lg bg-[#E95420] hover:brightness-110 text-white text-xs font-medium cursor-pointer shadow-md transition-all active:scale-95"
                      >
                        Carregar Perfil
                      </button>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {/* TAB 3: File Upload or Manual URL */}
          {activeTab === 'upload' && (
            <div className="space-y-3">
              <div
                onClick={() => fileInputRef.current?.click()}
                className="p-6 rounded-xl border-2 border-dashed border-white/20 hover:border-cyan-400/50 bg-white/5 hover:bg-white/10 text-center cursor-pointer transition-all flex flex-col items-center justify-center gap-2"
              >
                <Upload className="w-8 h-8 text-cyan-400" />
                <span className="text-xs text-neutral-200 font-medium">
                  Clique ou arraste uma foto/screenshot do QR Code
                </span>
                <span className="text-[10px] text-neutral-400">
                  Suporta PNG, JPG, WebP com o código do Google Cardboard
                </span>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept="image/*"
                  onChange={handleFileUpload}
                  className="hidden"
                />
              </div>

              {/* Manual URL input */}
              <div className="pt-2 border-t border-white/10 space-y-2">
                <label className="text-xs text-neutral-300 block">
                  Ou cole a URL direta do Google Cardboard:
                </label>
                <div className="flex gap-2">
                  <input
                    type="text"
                    value={manualInput}
                    onChange={(e) => setManualInput(e.target.value)}
                    placeholder="http://google.com/cardboard/cfg?p=..."
                    className="flex-1 py-1.5 px-2.5 rounded-lg bg-black/40 border border-white/15 text-xs text-white font-mono placeholder:text-neutral-500 focus:outline-none focus:border-cyan-400"
                  />
                  <button
                    onClick={handleManualApply}
                    className="py-1.5 px-3 rounded-lg bg-cyan-600 hover:bg-cyan-500 text-white text-xs font-medium cursor-pointer transition-colors"
                  >
                    Aplicar
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* Decoded Profile Details Card (When a profile is active) */}
          {detectedProfile && (
            <div className="p-3.5 rounded-xl bg-black/50 border border-white/15 space-y-2 text-xs">
              <div className="flex items-center justify-between">
                <span className="text-neutral-400 text-[10px] font-semibold tracking-wider uppercase">
                  Perfil Óptico Reconhecido
                </span>
                <span className="text-[10px] text-emerald-400 font-mono flex items-center gap-1">
                  <CheckCircle2 className="w-3 h-3" /> Efeito Olho de Peixe Desativado
                </span>
              </div>

              <div className="grid grid-cols-2 gap-2 text-[11px] font-mono">
                <div className="p-2 rounded-lg bg-white/5">
                  <span className="text-neutral-500 block text-[9px]">FABRICANTE</span>
                  <span className="text-white font-semibold">{detectedProfile.vendor}</span>
                </div>
                <div className="p-2 rounded-lg bg-white/5">
                  <span className="text-neutral-500 block text-[9px]">MODELO</span>
                  <span className="text-cyan-300 font-semibold">{detectedProfile.model}</span>
                </div>
                <div className="p-2 rounded-lg bg-white/5">
                  <span className="text-neutral-500 block text-[9px]">DISTÂNCIA DAS LENTES (IPD)</span>
                  <span className="text-amber-300 font-semibold">{detectedProfile.interLensDistanceMm} mm</span>
                </div>
                <div className="p-2 rounded-lg bg-white/5">
                  <span className="text-neutral-500 block text-[9px]">DISTÂNCIA TELA-LENTE</span>
                  <span className="text-emerald-300 font-semibold">{detectedProfile.screenToLensDistanceMm} mm</span>
                </div>
              </div>
            </div>
          )}

          {/* Quick toggle for Split Screen */}
          <div className="p-3 rounded-xl bg-white/5 border border-white/10 flex items-center justify-between text-xs">
            <div className="flex items-center gap-2">
              <Layers className="w-4 h-4 text-cyan-400" />
              <div>
                <span className="font-semibold block">Dividir Tela (Modo VR / Cardboard)</span>
                <span className="text-[10px] text-neutral-400">
                  Divide a câmera ao meio (metade de um lado e metade do outro)
                </span>
              </div>
            </div>
            <button
              onClick={onToggleSplitScreen}
              className={`py-1.5 px-3 rounded-lg text-xs font-medium cursor-pointer transition-all ${
                splitScreenVR
                  ? 'bg-cyan-500 text-black font-semibold'
                  : 'bg-white/10 text-white hover:bg-white/20'
              }`}
            >
              {splitScreenVR ? 'ATIVO' : 'Ativar'}
            </button>
          </div>
        </div>

        {/* Footer */}
        <div className="p-3 border-t border-white/10 bg-black/40 flex justify-end gap-2">
          <button
            onClick={onClose}
            className="py-1.5 px-4 rounded-lg bg-white/10 hover:bg-white/15 text-white text-xs font-medium cursor-pointer transition-colors"
          >
            Fechar
          </button>
        </div>
      </div>
    </div>
  );
};
