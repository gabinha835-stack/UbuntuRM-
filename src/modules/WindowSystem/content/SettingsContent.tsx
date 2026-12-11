import React, { useState, useEffect } from 'react';
import { SystemSettings } from '../../../types';
import { Camera, Eye, Sliders, Hand, Shield, Volume2, RefreshCw, Compass, Move, Pin } from 'lucide-react';
import { gyroscopeSystem, DevicePose } from '../../Sensors/GyroscopeSystem';
import { ubuntuRM3DoF, UbuntuRM3DoFState } from '../../Sensors/UbuntuRM3DoF';

interface SettingsContentProps {
  settings: SystemSettings;
  onUpdateSettings: (newSettings: Partial<SystemSettings>) => void;
  onToggleCameraFacing: () => void;
}

export const SettingsContent: React.FC<SettingsContentProps> = ({
  settings,
  onUpdateSettings,
  onToggleCameraFacing,
}) => {
  const [pose, setPose] = useState<DevicePose>(() => gyroscopeSystem.getCurrentPose());
  const [dof3State, setDof3State] = useState<UbuntuRM3DoFState>(() => ubuntuRM3DoF.getState());
  const [invert, setInvert] = useState(() => gyroscopeSystem.getInvertAxes());
  const [simYaw, setSimYaw] = useState<number>(0);
  const [simPitch, setSimPitch] = useState<number>(0);

  useEffect(() => {
    const unsub = gyroscopeSystem.subscribe((_, p) => {
      setPose(p);
    });
    const unsub3dof = ubuntuRM3DoF.subscribe((st) => {
      setDof3State(st);
    });
    return () => {
      unsub();
      unsub3dof();
    };
  }, []);

  const handleResetDockPosition = () => {
    try {
      localStorage.removeItem('ubunturm_dock_pos');
      window.location.reload();
    } catch {
      // ignore
    }
  };

  const handleSimulatePan = (yaw: number, pitch: number) => {
    setSimYaw(yaw);
    setSimPitch(pitch);
    gyroscopeSystem.setSimulatedAngles(yaw, pitch);
  };

  return (
    <div className="p-4 h-full flex flex-col text-white overflow-y-auto space-y-4">
      {/* Gyroscope Sensor & Spatial Wall Anchoring Section */}
      <div className="p-3.5 rounded-xl bg-black/40 border border-white/10 space-y-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Compass className="w-4 h-4 text-cyan-400" />
            <span className="text-xs font-semibold">Giroscópio & Fixação na Parede (MR)</span>
          </div>
          <span className={`text-[10px] px-2 py-0.5 rounded font-mono ${
            settings.gyroscopeEnabled ? 'bg-cyan-500/20 text-cyan-300' : 'bg-neutral-700 text-neutral-400'
          }`}>
            {settings.gyroscopeEnabled ? 'ATIVO' : 'DESATIVADO'}
          </span>
        </div>

        <p className="text-[11px] text-neutral-300 leading-relaxed">
          Quando você posiciona a dock ou qualquer janela em um ponto da parede física ou sala, o giroscópio tranca a coordenada 3D exata. Ao mover ou virar o dispositivo, os elementos permanecem exatamente fixados no mesmo lugar no mundo real.
        </p>

        {/* Live Sensor Telemetry */}
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 p-2 rounded-lg bg-white/5 font-mono text-[10px] text-neutral-300">
          <div>
            <span className="text-neutral-500 block">AZIMUTE (YAW)</span>
            <span className="text-cyan-300 font-semibold">{pose.yaw.toFixed(1)}°</span>
          </div>
          <div>
            <span className="text-neutral-500 block">ELEVAÇÃO (PITCH)</span>
            <span className="text-emerald-300 font-semibold">{pose.pitch.toFixed(1)}°</span>
          </div>
          <div>
            <span className="text-neutral-500 block">TRANSLAÇÃO 6DoF</span>
            <span className="text-purple-300 font-semibold">X:{pose.posX.toFixed(2)} Y:{pose.posY.toFixed(2)} Z:{pose.posZ.toFixed(2)} m ({pose.motionMode === '6dof' ? '6DoF' : '3DoF'})</span>
          </div>
          <div>
            <span className="text-neutral-500 block">PROFUNDIDADE Z</span>
            <span className="text-amber-300 font-semibold">{(pose.posZ ?? 0).toFixed(2)}m</span>
          </div>
        </div>

        <div className="p-2 rounded-lg bg-cyan-950/40 border border-cyan-500/20 text-[10px] text-cyan-200">
          <span className="font-bold block mb-0.5">Modo 6DoF / 3DoF Ativado:</span>
          A Dock e as janelas ficam trancadas no mundo físico real. Ao virar a cabeça ou se mover, os painéis não te seguem: ficam absolutamente parados no lugar. No desktop, você também pode mover a câmera virtual usando <kbd className="px-1 py-0.2 bg-white/10 rounded">W</kbd><kbd className="px-1 py-0.2 bg-white/10 rounded">A</kbd><kbd className="px-1 py-0.2 bg-white/10 rounded">S</kbd><kbd className="px-1 py-0.2 bg-white/10 rounded">D</kbd> e zoom na roda do mouse.
        </div>

        <div className="flex items-center justify-between pt-1">
          <span className="text-xs text-neutral-300">Ativar Giroscópio & Fixação</span>
          <input
            type="checkbox"
            checked={settings.gyroscopeEnabled}
            onChange={(e) => onUpdateSettings({ gyroscopeEnabled: e.target.checked })}
            className="w-4 h-4 accent-cyan-400 cursor-pointer"
          />
        </div>

        {settings.gyroscopeEnabled && (
          <div className="space-y-1.5 pt-1">
            <div className="flex justify-between text-xs text-neutral-300">
              <span>Sensibilidade da Fixação Espacial</span>
              <span className="font-mono text-cyan-300">{settings.gyroscopeSensitivity.toFixed(1)}x</span>
            </div>
            <input
              type="range"
              min="0.3"
              max="2.5"
              step="0.1"
              value={settings.gyroscopeSensitivity}
              onChange={(e) => onUpdateSettings({ gyroscopeSensitivity: parseFloat(e.target.value) })}
              className="w-full accent-cyan-400 cursor-pointer"
            />
            <div className="flex items-center justify-between text-xs text-neutral-300 pt-1">
              <span>Inverter esquerda/direita</span>
              <input
                type="checkbox"
                checked={invert.yaw}
                onChange={(e) => {
                  gyroscopeSystem.setInvertAxes({ yaw: e.target.checked });
                  setInvert(gyroscopeSystem.getInvertAxes());
                }}
                className="w-4 h-4 accent-cyan-400 cursor-pointer"
              />
            </div>
            <div className="flex items-center justify-between text-xs text-neutral-300">
              <span>Inverter cima/baixo</span>
              <input
                type="checkbox"
                checked={invert.pitch}
                onChange={(e) => {
                  gyroscopeSystem.setInvertAxes({ pitch: e.target.checked });
                  setInvert(gyroscopeSystem.getInvertAxes());
                }}
                className="w-4 h-4 accent-cyan-400 cursor-pointer"
              />
            </div>
          </div>
        )}

        {/* UbuntuRM 3DoF JavaScript Engine Card */}
        <div className="p-2.5 rounded-lg bg-emerald-950/30 border border-emerald-500/20 space-y-2">
          <div className="flex items-center justify-between text-[11px]">
            <span className="font-semibold text-emerald-300 flex items-center gap-1.5">
              <span className="w-2 h-2 rounded-full bg-emerald-400 animate-pulse"></span>
              Motor UbuntuRM3DoF (JavaScript)
            </span>
            <span className="text-[10px] font-mono text-emerald-400 bg-emerald-500/10 px-1.5 py-0.5 rounded border border-emerald-500/20">
              window.ubuntuRM3DoF
            </span>
          </div>

          <div className="grid grid-cols-3 gap-1.5 font-mono text-[10px]">
            <div className="bg-black/30 p-1.5 rounded border border-white/5">
              <span className="text-neutral-400 block text-[9px]">YAW (GUINADA)</span>
              <span className="text-cyan-300 font-semibold">{dof3State.yaw.toFixed(1)}°</span>
            </div>
            <div className="bg-black/30 p-1.5 rounded border border-white/5">
              <span className="text-neutral-400 block text-[9px]">PITCH (ARFAGEM)</span>
              <span className="text-emerald-300 font-semibold">{dof3State.pitch.toFixed(1)}°</span>
            </div>
            <div className="bg-black/30 p-1.5 rounded border border-white/5">
              <span className="text-neutral-400 block text-[9px]">ROLL (ROLAGEM)</span>
              <span className="text-amber-300 font-semibold">{dof3State.roll.toFixed(1)}°</span>
            </div>
          </div>

          <div className="space-y-1 pt-1">
            <div className="flex justify-between text-[10px] text-neutral-300">
              <span>Filtro de Suavização (Lerp factor)</span>
              <span className="font-mono text-emerald-300">{(dof3State.smoothing * 100).toFixed(0)}%</span>
            </div>
            <input
              type="range"
              min="0.05"
              max="0.95"
              step="0.01"
              value={dof3State.smoothing}
              onChange={(e) => {
                const val = parseFloat(e.target.value);
                ubuntuRM3DoF.setSmoothing(val);
                setDof3State((prev) => ({ ...prev, smoothing: val }));
              }}
              className="w-full accent-emerald-400 cursor-pointer"
            />
          </div>

          <div className="flex items-center justify-between text-[9px] text-neutral-400 pt-0.5">
            <span>Permissão: <strong className="text-emerald-300">{dof3State.permissionState}</strong></span>
            <span className="text-emerald-400/80">Sensor: {dof3State.isReceiving ? 'Recebendo' : 'Não recebendo'}</span>
          </div>

          {/* Direct Activation Button if not enabled */}
          {(!dof3State.enabled || dof3State.permissionState === 'prompt') && (
            <button
              onClick={async () => {
                await ubuntuRM3DoF.activate();
              }}
              disabled={dof3State.permissionState === 'unsupported'}
              className="w-full py-1.5 px-3 rounded-lg bg-gradient-to-r from-emerald-600 to-cyan-600 hover:brightness-110 text-white font-bold text-xs flex items-center justify-center gap-1.5 cursor-pointer disabled:opacity-50 transition-all shadow-md"
            >
              <Compass className="w-3.5 h-3.5" />
              <span>ATIVAR 3DoF</span>
            </button>
          )}
        </div>

        {/* Recalibrate & Reset Buttons */}
        <div className="flex gap-2 pt-1">
          <button
            onClick={() => {
              gyroscopeSystem.recenter();
              setSimYaw(0);
              setSimPitch(0);
            }}
            className="flex-1 py-1.5 px-2 rounded-lg bg-cyan-500/20 hover:bg-cyan-500/30 border border-cyan-500/30 text-xs text-cyan-200 flex items-center justify-center gap-1.5 cursor-pointer transition-colors"
          >
            <Compass className="w-3.5 h-3.5 text-cyan-300" />
            <span>Recalibrar Centro</span>
          </button>
          <button
            onClick={handleResetDockPosition}
            title="Redefine a Dock para a posição inicial à esquerda"
            className="py-1.5 px-3 rounded-lg bg-white/5 hover:bg-white/15 border border-white/10 text-xs text-neutral-300 flex items-center justify-center gap-1.5 cursor-pointer transition-colors"
          >
            <Move className="w-3.5 h-3.5 text-neutral-400" />
            <span>Resetar Dock</span>
          </button>
        </div>

        {/* Interactive 360° Simulator for previewing room panning */}
        <div className="p-2.5 rounded-lg bg-white/5 border border-white/10 space-y-2">
          <div className="flex items-center justify-between text-[11px]">
            <span className="text-neutral-300 font-semibold flex items-center gap-1">
              <Eye className="w-3 h-3 text-cyan-400" />
              Simulador de Câmera 360° (Girar Cabeça)
            </span>
            <button
              onClick={() => handleSimulatePan(0, 0)}
              className="text-[10px] text-cyan-400 hover:underline"
            >
              Resetar
            </button>
          </div>
          <div className="space-y-1">
            <div className="flex justify-between text-[10px] text-neutral-400">
              <span>Girar para Esquerda / Direita (Yaw)</span>
              <span className="font-mono text-cyan-300">{Math.round(simYaw)}°</span>
            </div>
            <input
              type="range"
              min="-45"
              max="45"
              step="1"
              value={simYaw}
              onChange={(e) => handleSimulatePan(parseFloat(e.target.value), simPitch)}
              className="w-full accent-cyan-400 cursor-pointer"
            />
          </div>
          <div className="space-y-1">
            <div className="flex justify-between text-[10px] text-neutral-400">
              <span>Inclinar Cima / Baixo (Pitch)</span>
              <span className="font-mono text-emerald-300">{Math.round(simPitch)}°</span>
            </div>
            <input
              type="range"
              min="-35"
              max="35"
              step="1"
              value={simPitch}
              onChange={(e) => handleSimulatePan(simYaw, parseFloat(e.target.value))}
              className="w-full accent-emerald-400 cursor-pointer"
            />
          </div>
          <p className="text-[9px] text-neutral-400">
            Arraste os controles para simular virar o celular e veja as janelas e a dock continuarem fixadas na mesma parede!
          </p>
        </div>
      </div>

      {/* Camera Section */}
      <div className="p-3.5 rounded-xl bg-black/40 border border-white/10 space-y-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Camera className="w-4 h-4 text-[#E95420]" />
            <span className="text-xs font-semibold">Sensor de Câmera Real</span>
          </div>
          <span className="text-[10px] px-2 py-0.5 rounded bg-emerald-500/20 text-emerald-300 font-mono">
            {settings.cameraFacing === 'environment' ? 'Traseira (Mundo Real)' : 'Frontal'}
          </span>
        </div>

        <p className="text-[11px] text-neutral-300 leading-relaxed">
          O UbuntuRM transmite a imagem em tempo real do ambiente sem 3D artificial, garantindo visão desobstruída do mundo físico.
        </p>

        <button
          onClick={onToggleCameraFacing}
          className="w-full py-2 px-3 rounded-lg bg-white/10 hover:bg-white/15 border border-white/15 text-xs text-neutral-200 flex items-center justify-center gap-2 cursor-pointer transition-colors"
        >
          <RefreshCw className="w-3.5 h-3.5 text-[#E95420]" />
          <span>Mudar para Câmera {settings.cameraFacing === 'environment' ? 'Frontal' : 'Traseira'}</span>
        </button>
      </div>

      {/* Interface Appearance / Translucency */}
      <div className="p-3.5 rounded-xl bg-black/40 border border-white/10 space-y-3">
        <div className="flex items-center gap-2">
          <Sliders className="w-4 h-4 text-[#E95420]" />
          <span className="text-xs font-semibold">Aparência da Camada MR</span>
        </div>

        <div className="space-y-1.5">
          <div className="flex justify-between text-xs text-neutral-300">
            <span>Opacidade do Vidro Translúcido</span>
            <span className="font-mono text-amber-300">{Math.round(settings.uiOpacity * 100)}%</span>
          </div>
          <input
            type="range"
            min="0.30"
            max="0.95"
            step="0.05"
            value={settings.uiOpacity}
            onChange={(e) => onUpdateSettings({ uiOpacity: parseFloat(e.target.value) })}
            className="w-full accent-[#E95420] cursor-pointer"
          />
          <p className="text-[10px] text-neutral-400">
            Menor opacidade permite ver mais o ambiente real através das janelas.
          </p>
        </div>

        <div className="flex items-center justify-between pt-2 border-t border-white/10">
          <span className="text-xs text-neutral-300">Desfoque Óptico (Backdrop Blur)</span>
          <input
            type="checkbox"
            checked={settings.glassBlur}
            onChange={(e) => onUpdateSettings({ glassBlur: e.target.checked })}
            className="w-4 h-4 accent-[#E95420] cursor-pointer"
          />
        </div>

        <div className="flex items-center justify-between pt-2 border-t border-white/10">
          <span className="text-xs text-neutral-300">Exibir Estatísticas da Câmera (FPS/ms)</span>
          <input
            type="checkbox"
            checked={settings.showCameraStats}
            onChange={(e) => onUpdateSettings({ showCameraStats: e.target.checked })}
            className="w-4 h-4 accent-[#E95420] cursor-pointer"
          />
        </div>
      </div>

      {/* HandTracking & Gesture System Section: Air Click & Pinch Move */}
      <div className="p-3.5 rounded-xl bg-black/40 border border-white/10 space-y-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Hand className="w-4 h-4 text-emerald-400" />
            <span className="text-xs font-semibold">Interação por Mãos (Air Click & Pinça)</span>
          </div>
          <span className="text-[10px] px-2 py-0.5 rounded bg-emerald-500/20 text-emerald-300 font-mono">
            SISTEMA MODULAR ATIVO
          </span>
        </div>

        <div className="p-2.5 rounded-lg bg-white/5 border border-white/10 space-y-1 text-[11px] text-neutral-300 leading-relaxed">
          <p>
            ☝️ <strong className="text-cyan-300">Air Click (Somente Indicador):</strong> Aponte o dedo indicador para qualquer botão e faça um movimento para frente ➔ para trás para clicar.
          </p>
          <p>
            🤏 <strong className="text-amber-300">Pinça (Arrastar / Mover):</strong> Junte o polegar e indicador para mover janelas, arrastar a Dock ou rolar a página verticalmente.
          </p>
        </div>

        {/* Air Click Settings */}
        <div className="p-2.5 rounded-lg bg-cyan-950/20 border border-cyan-500/20 space-y-2.5">
          <div className="flex items-center justify-between text-xs font-semibold text-cyan-300">
            <span>☝️ Ajustes do Air Click</span>
            <span className="text-[10px] font-mono text-neutral-400">Dedo Indicador</span>
          </div>

          <div className="space-y-1">
            <div className="flex justify-between text-xs text-neutral-300">
              <span>Distância Mínima (airClickDistance)</span>
              <span className="font-mono text-cyan-300">{(settings.airClickDistance * 1000).toFixed(0)} mm rel.</span>
            </div>
            <input
              type="range"
              min="0.02"
              max="0.08"
              step="0.005"
              value={settings.airClickDistance}
              onChange={(e) => onUpdateSettings({ airClickDistance: parseFloat(e.target.value) })}
              className="w-full accent-cyan-400 cursor-pointer"
            />
          </div>

          <div className="space-y-1">
            <div className="flex justify-between text-xs text-neutral-300">
              <span>Velocidade Máxima (airClickSpeed)</span>
              <span className="font-mono text-cyan-300">{settings.airClickSpeed} ms</span>
            </div>
            <input
              type="range"
              min="200"
              max="700"
              step="20"
              value={settings.airClickSpeed}
              onChange={(e) => onUpdateSettings({ airClickSpeed: parseInt(e.target.value, 10) })}
              className="w-full accent-cyan-400 cursor-pointer"
            />
          </div>

          <div className="space-y-1">
            <div className="flex justify-between text-xs text-neutral-300">
              <span>Tempo de Cooldown (airClickCooldown)</span>
              <span className="font-mono text-cyan-300">{settings.airClickCooldown} ms</span>
            </div>
            <input
              type="range"
              min="150"
              max="600"
              step="15"
              value={settings.airClickCooldown}
              onChange={(e) => onUpdateSettings({ airClickCooldown: parseInt(e.target.value, 10) })}
              className="w-full accent-cyan-400 cursor-pointer"
            />
          </div>

          <div className="space-y-1">
            <div className="flex justify-between text-xs text-neutral-300">
              <span>Sensibilidade (airClickSensitivity)</span>
              <span className="font-mono text-cyan-300">{settings.airClickSensitivity.toFixed(2)}x</span>
            </div>
            <input
              type="range"
              min="0.5"
              max="2.0"
              step="0.1"
              value={settings.airClickSensitivity}
              onChange={(e) => onUpdateSettings({ airClickSensitivity: parseFloat(e.target.value) })}
              className="w-full accent-cyan-400 cursor-pointer"
            />
          </div>
        </div>

        {/* Pinch Move Settings */}
        <div className="p-2.5 rounded-lg bg-amber-950/20 border border-amber-500/20 space-y-2.5">
          <div className="flex items-center justify-between text-xs font-semibold text-amber-300">
            <span>🤏 Ajustes da Pinça (Pinch Move)</span>
            <span className="text-[10px] font-mono text-neutral-400">Mover / Rolar</span>
          </div>

          <div className="space-y-1">
            <div className="flex justify-between text-xs text-neutral-300">
              <span>Sensibilidade de Arrasto (pinchMoveSensitivity)</span>
              <span className="font-mono text-amber-300">{settings.pinchMoveSensitivity.toFixed(2)}x</span>
            </div>
            <input
              type="range"
              min="0.5"
              max="2.0"
              step="0.1"
              value={settings.pinchMoveSensitivity}
              onChange={(e) => onUpdateSettings({ pinchMoveSensitivity: parseFloat(e.target.value) })}
              className="w-full accent-amber-400 cursor-pointer"
            />
          </div>

          <div className="space-y-1">
            <div className="flex justify-between text-xs text-neutral-300">
              <span>Suavização de Tremor (pinchMoveSmoothing)</span>
              <span className="font-mono text-amber-300">{Math.round(settings.pinchMoveSmoothing * 100)}%</span>
            </div>
            <input
              type="range"
              min="0.10"
              max="0.80"
              step="0.05"
              value={settings.pinchMoveSmoothing}
              onChange={(e) => onUpdateSettings({ pinchMoveSmoothing: parseFloat(e.target.value) })}
              className="w-full accent-amber-400 cursor-pointer"
            />
            <p className="text-[9px] text-neutral-400">
              Filtro estabilizador para amortecer micro-tremores naturais da mão durante o arrasto.
            </p>
          </div>
        </div>
      </div>

      {/* Philosophy note */}
      <div className="p-3 rounded-xl bg-neutral-900/60 text-[10px] text-neutral-400 border border-white/5">
        "UbuntuRM: Realidade mista com a liberdade do Linux." O sistema respeita sua visão do mundo real sem isolamento em mundos virtuais.
      </div>
    </div>
  );
};
