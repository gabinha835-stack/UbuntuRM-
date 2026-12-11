/**
 * GyroscopeSystem.ts
 * 
 * Mixed Reality Spatial Anchoring & Projection Engine for UbuntuRM.
 * Consome a orientação 3DoF a partir da ÚNICA fonte de verdade (UbuntuRM3DoF)
 * e projeta as âncoras espaciais (World Anchors) no espaço físico para a Dock e Janelas.
 * 
 * Cadeia unificada:
 * DeviceOrientationEvent -> UbuntuRM3DoF -> yaw/pitch/roll -> GyroscopeSystem -> World Anchors -> Dock + janelas
 */

import { WorldAnchor } from '../../types';
import { ubuntuRM3DoF, UbuntuRM3DoFState, angleDifference } from './UbuntuRM3DoF';
import { gabi6dof } from './Gabi6DOF';

export interface SpatialOffset {
  x: number;
  y: number;
  rotateX: number;
  rotateY: number;
  rawBeta: number;
  rawGamma: number;
  rawAlpha: number;
  isAvailable: boolean;
}

export interface DevicePose {
  yaw: number; // Azimute em graus (-180 a +180)
  pitch: number; // Elevação em graus (-90 a +90)
  roll: number; // Horizonte em graus (-180 a +180)
  posX: number; // Translação X em metros
  posY: number; // Translação Y em metros
  posZ: number; // Translação Z em metros
  rawBeta: number;
  rawGamma: number;
  rawAlpha: number;
  isAvailable: boolean;
  isSimulated: boolean;
  motionMode: '6dof' | '3dof';
}

export interface SpatialProjection {
  x: number;
  y: number;
  rotateX: number;
  rotateY: number;
  rotateZ: number;
  scale?: number;
  isOffscreen: boolean;
  offscreenDirection?: 'left' | 'right' | 'up' | 'down';
  distanceDegrees: number;
  isAnchored: boolean;
}

function readFlag(key: string, fallback: boolean): boolean {
  try {
    const v = typeof localStorage !== 'undefined' ? localStorage.getItem(key) : null;
    return v === null ? fallback : v === '1';
  } catch {
    return fallback;
  }
}

function writeFlag(key: string, value: boolean) {
  try {
    localStorage.setItem(key, value ? '1' : '0');
  } catch {
    /* sem armazenamento: vale só nesta sessão */
  }
}

/** Distância virtual (m) em que as janelas ficam do usuário. */
const WINDOW_DISTANCE_M = 1.5;

type GyroListener = (offset: SpatialOffset, pose: DevicePose) => void;

export class GyroscopeSystem {
  private static instance: GyroscopeSystem;
  private listeners: Set<GyroListener> = new Set();
  private isListening: boolean = false;
  private sensitivity: number = 1.0;
  /** Inverte esquerda/direita (yaw) e cima/baixo (pitch) da fixação espacial. Padrão: invertido. */
  private invertYaw: boolean = readFlag('ubunturm.invertYaw', true);
  private invertPitch: boolean = readFlag('ubunturm.invertPitch', true);
  private enabled: boolean = true;
  private animationFrameId: number | null = null;

  // Estado atual unificado da pose da cabeça
  private currentPose: DevicePose = {
    yaw: 0,
    pitch: 0,
    roll: 0,
    posX: 0,
    posY: 0,
    posZ: 0,
    rawBeta: 0,
    rawGamma: 0,
    rawAlpha: 0,
    isAvailable: false,
    isSimulated: true,
    motionMode: '3dof',
  };

  // Simulação desktop (mouse / teclado)
  private simulatedYaw: number = 0;
  private simulatedPitch: number = 0;
  private simulatedPosX: number = 0;
  private simulatedPosY: number = 0;
  private simulatedPosZ: number = 0;
  private lastMouseMoveTime: number = 0;

  // Offset suave legado
  private smoothX: number = 0;
  private smoothY: number = 0;

  private constructor() {
    this.init();
  }

  public static getInstance(): GyroscopeSystem {
    if (!GyroscopeSystem.instance) {
      GyroscopeSystem.instance = new GyroscopeSystem();
    }
    return GyroscopeSystem.instance;
  }

  private init() {
    if (typeof window === 'undefined') return;

    // Subscreve ao motor único UbuntuRM3DoF para receber yaw, pitch, roll
    ubuntuRM3DoF.subscribe((dofState: UbuntuRM3DoFState) => {
      this.handle3DoFUpdate(dofState);
    });

    this.startListening();
    this.startLoop();
  }

  /**
   * Recebe os dados de orientação do UbuntuRM3DoF (sem aplicar smoothing duplicado)
   */
  private handle3DoFUpdate(dofState: UbuntuRM3DoFState) {
    if (dofState.isReceiving || dofState.enabled) {
      this.currentPose.yaw = dofState.yaw;
      this.currentPose.pitch = dofState.pitch;
      this.currentPose.roll = dofState.roll;
      this.currentPose.rawAlpha = dofState.rawAlpha;
      this.currentPose.rawBeta = dofState.rawBeta;
      this.currentPose.rawGamma = dofState.rawGamma;
      this.currentPose.isAvailable = dofState.isAvailable;
      this.currentPose.isSimulated = !dofState.isReceiving;
    }
  }

  /**
   * Inicia o fluxo de permissão e ativação delegando exclusivamente ao UbuntuRM3DoF
   */
  public async requestPermission(): Promise<boolean> {
    // O ubuntuRM3DoF avisa o Gabi6DOF (evento) para pedir o DeviceMotion no mesmo gesto.
    const res = await ubuntuRM3DoF.activate();
    return res.success;
  }

  /**
   * Listeners de entrada (desktop mouse/teclado).
   * ATENÇÃO: NÃO anexa DeviceOrientationEvent aqui! Apenas UbuntuRM3DoF escuta orientação.
   */
  public startListening() {
    if (this.isListening || typeof window === 'undefined') return;

    window.addEventListener('mousemove', this.handleMouseMove);
    window.addEventListener('keydown', this.handleKeyDown);
    window.addEventListener('wheel', this.handleWheel, { passive: true });
    this.isListening = true;
  }

  public stopListening() {
    if (!this.isListening || typeof window === 'undefined') return;

    window.removeEventListener('mousemove', this.handleMouseMove);
    window.removeEventListener('keydown', this.handleKeyDown);
    window.removeEventListener('wheel', this.handleWheel);
    this.isListening = false;
  }

  /**
   * Simulação desktop com mouse quando não houver sensor físico emitindo
   */
  private handleMouseMove = (e: MouseEvent) => {
    // Se o sensor físico real estiver emitindo dados, não sobreponha com o mouse
    if (ubuntuRM3DoF.isReceiving) return;

    this.lastMouseMoveTime = Date.now();
    const normX = (e.clientX / window.innerWidth - 0.5) * 2; // -1 a 1
    const normY = (e.clientY / window.innerHeight - 0.5) * 2; // -1 a 1

    this.simulatedYaw = normX * 45;
    this.simulatedPitch = -normY * 30;
  };

  /**
   * Teclas de translação virtual no desktop (WASD)
   */
  private handleKeyDown = (e: KeyboardEvent) => {
    if (['INPUT', 'TEXTAREA'].includes((e.target as HTMLElement)?.tagName)) return;
    const step = 0.05;
    if (e.key === 'w' || e.key === 'W' || e.key === 'ArrowUp') {
      this.simulatedPosZ -= step;
    } else if (e.key === 's' || e.key === 'S' || e.key === 'ArrowDown') {
      this.simulatedPosZ += step;
    } else if (e.key === 'a' || e.key === 'A' || e.key === 'ArrowLeft') {
      this.simulatedPosX -= step;
    } else if (e.key === 'd' || e.key === 'D' || e.key === 'ArrowRight') {
      this.simulatedPosX += step;
    }
  };

  private handleWheel = (e: WheelEvent) => {
    if (!ubuntuRM3DoF.isReceiving) {
      this.simulatedPosZ += Math.sign(e.deltaY) * 0.04;
      this.simulatedPosZ = Math.max(-1.2, Math.min(1.8, this.simulatedPosZ));
    }
  };

  public setSimulatedAngles(yaw: number, pitch: number, posX: number = 0, posY: number = 0, posZ: number = 0) {
    this.simulatedYaw = yaw;
    this.simulatedPitch = pitch;
    this.simulatedPosX = posX;
    this.simulatedPosY = posY;
    this.simulatedPosZ = posZ;
  }

  /**
   * Recalibra o centro espacial: a orientação física atual vira (0, 0, 0)
   */
  public recenter() {
    ubuntuRM3DoF.recenter();
    gabi6dof.recenter();

    this.simulatedYaw = 0;
    this.simulatedPitch = 0;
    this.simulatedPosX = 0;
    this.simulatedPosY = 0;
    this.simulatedPosZ = 0;
    this.smoothX = 0;
    this.smoothY = 0;
  }

  public setEnabled(enabled: boolean) {
    this.enabled = enabled;
    ubuntuRM3DoF.setEnabled(enabled);
  }

  public getInvertAxes(): { yaw: boolean; pitch: boolean } {
    return { yaw: this.invertYaw, pitch: this.invertPitch };
  }

  public setInvertAxes(opts: { yaw?: boolean; pitch?: boolean }) {
    if (opts.yaw !== undefined) {
      this.invertYaw = opts.yaw;
      writeFlag('ubunturm.invertYaw', opts.yaw);
    }
    if (opts.pitch !== undefined) {
      this.invertPitch = opts.pitch;
      writeFlag('ubunturm.invertPitch', opts.pitch);
    }
  }

  public setSensitivity(multiplier: number) {
    this.sensitivity = Math.max(0.1, Math.min(3.0, multiplier));
  }

  public subscribe(listener: GyroListener): () => void {
    this.listeners.add(listener);
    listener(this.getCurrentOffset(), this.getCurrentPose());
    return () => this.listeners.delete(listener);
  }

  public getCurrentPose(): DevicePose {
    return { ...this.currentPose };
  }

  public getCurrentOffset(): SpatialOffset {
    return {
      x: this.smoothX,
      y: this.smoothY,
      rotateX: this.currentPose.pitch * 0.4,
      rotateY: -this.currentPose.yaw * 0.4,
      rawBeta: this.currentPose.rawBeta,
      rawGamma: this.currentPose.rawGamma,
      rawAlpha: this.currentPose.rawAlpha,
      isAvailable: this.currentPose.isAvailable,
    };
  }

  /**
   * Cria uma âncora espacial (World Anchor) travada no espaço físico
   */
  public createAnchor(
    screenX: number,
    screenY: number,
    isAnchored: boolean = true,
    trackingMode: '6dof' | '3dof' | 'head_locked' = '3dof'
  ): WorldAnchor {
    const pose = this.getCurrentPose();
    return {
      yaw: pose.yaw,
      pitch: pose.pitch,
      roll: pose.roll,
      posX: pose.posX,
      posY: pose.posY,
      posZ: pose.posZ,
      screenX,
      screenY,
      isAnchored,
      trackingMode,
    };
  }

  /**
   * Calcula a projeção espacial da âncora travada no mundo físico.
   * Utiliza cálculo de diferença angular circular contínua (angleDifference).
   */
  public calculateSpatialProjection(
    anchor: WorldAnchor | undefined,
    fallbackPos: { x: number; y: number },
    isInteracting: boolean = false
  ): SpatialProjection {
    if (!this.enabled || !anchor || !anchor.isAnchored || isInteracting || anchor.trackingMode === 'head_locked') {
      return {
        x: fallbackPos.x,
        y: fallbackPos.y,
        rotateX: 0,
        rotateY: 0,
        rotateZ: 0,
        scale: 1.0,
        isOffscreen: false,
        distanceDegrees: 0,
        isAnchored: !!anchor?.isAnchored && anchor?.trackingMode !== 'head_locked',
      };
    }

    const pose = this.currentPose;
    const screenW = typeof window !== 'undefined' ? window.innerWidth : 1280;
    const screenH = typeof window !== 'undefined' ? window.innerHeight : 720;

    // Diferença angular circular contínua entre a pose atual e a âncora travada
    const deltaYaw = angleDifference(anchor.yaw, pose.yaw);
    const deltaPitch = pose.pitch - anchor.pitch;
    const deltaRoll = angleDifference(anchor.roll || 0, pose.roll || 0);

    // Campo de visão horizontal (~65°)
    const fovDegrees = 65;
    const pixelsPerDegree = (screenW / fovDegrees) * this.sensitivity;

    // 3DoF World-Locking:
    // Ao girar a cabeça para a direita (+deltaYaw), o elemento ancorado na sala desloca para a esquerda na tela
    const sx = this.invertYaw ? -1 : 1;
    const sy = this.invertPitch ? -1 : 1;
    let angleX = -deltaYaw * sx;
    // Ao inclinar a cabeça para cima (+deltaPitch), o elemento ancorado desloca para baixo na tela
    let angleY = deltaPitch * sy;
    let scale = 1.0;

    // 6DoF: se o rastreamento de translação está ativo, a janela fica presa no espaço também
    // quando o usuário se desloca (paralaxe lateral/vertical e aproximação/afastamento).
    if (pose.motionMode === '6dof' && anchor.trackingMode === '6dof') {
      const dx = pose.posX - (anchor.posX ?? 0);
      const dy = pose.posY - (anchor.posY ?? 0);
      const dz = pose.posZ - (anchor.posZ ?? 0);
      const D = WINDOW_DISTANCE_M;
      const yawA = (anchor.yaw * Math.PI) / 180;
      const yawC = (pose.yaw * Math.PI) / 180;
      // Vetor do usuário até a janela, no referencial do mundo (x direita, z para trás).
      const vx = D * Math.sin(yawA) - dx;
      const vz = -D * Math.cos(yawA) - dz;
      // Eixos da câmera atual: frente f = (sin ψ, -cos ψ), direita r = (cos ψ, sin ψ).
      const zc = vx * Math.sin(yawC) - vz * Math.cos(yawC);
      const xc = vx * Math.cos(yawC) + vz * Math.sin(yawC);
      // A parte de rotação segue a inversão; a de translação (paralaxe) não.
      angleX = -deltaYaw * sx + ((Math.atan2(xc, zc) * 180) / Math.PI + deltaYaw);
      // Subir o corpo faz a janela parecer descer.
      angleY = deltaPitch * sy + (Math.atan2(dy, Math.max(zc, 0.2)) * 180) / Math.PI;
      scale = Math.max(0.6, Math.min(1.8, D / Math.max(zc, D * 0.4)));
    }

    const projectedX = anchor.screenX + angleX * pixelsPerDegree;
    const projectedY = anchor.screenY + angleY * pixelsPerDegree;

    // Rotação de perspectiva 3D realista
    const rotateY = Math.max(-45, Math.min(45, -deltaYaw * sx * 0.65));
    const rotateX = Math.max(-45, Math.min(45, deltaPitch * sy * 0.65));
    const rotateZ = Math.max(-30, Math.min(30, -deltaRoll * 0.45));

    const distanceDegrees = Math.hypot(deltaYaw, deltaPitch);
    const margin = 50;
    const isOffscreen =
      projectedX < -margin ||
      projectedX > screenW + margin ||
      projectedY < -margin ||
      projectedY > screenH + margin;

    let offscreenDirection: 'left' | 'right' | 'up' | 'down' | undefined = undefined;
    if (isOffscreen) {
      if (Math.abs(deltaYaw) > Math.abs(deltaPitch)) {
        offscreenDirection = deltaYaw > 0 ? 'left' : 'right';
      } else {
        offscreenDirection = deltaPitch > 0 ? 'down' : 'up';
      }
    }

    return {
      x: projectedX,
      y: projectedY,
      rotateX,
      rotateY,
      rotateZ,
      scale,
      isOffscreen,
      offscreenDirection,
      distanceDegrees,
      isAnchored: true,
    };
  }

  /**
   * Loop a 60 FPS para sincronização com requestAnimationFrame
   */
  private startLoop() {
    let lastSig = '';
    const loop = () => {
      if (this.enabled) {
        if (!ubuntuRM3DoF.isReceiving) {
          // Se não houver sensor físico emitindo, atualiza via simulação desktop
          this.currentPose.yaw = this.simulatedYaw;
          this.currentPose.pitch = this.simulatedPitch;
          this.currentPose.roll = 0;
          this.currentPose.posX = this.simulatedPosX;
          this.currentPose.posY = this.simulatedPosY;
          this.currentPose.posZ = this.simulatedPosZ;
          this.currentPose.isAvailable = false;
          this.currentPose.isSimulated = true;
          this.currentPose.motionMode = '3dof';
        } else {
          // Sensor real: translação vem do Gabi6DOF; sem ela, fica em 3DoF puro.
          const g = gabi6dof.update();
          if (g.state === 'tracking') {
            this.currentPose.posX = g.position[0];
            this.currentPose.posY = g.position[1];
            this.currentPose.posZ = g.position[2];
            this.currentPose.motionMode = '6dof';
          } else {
            this.currentPose.posX = 0;
            this.currentPose.posY = 0;
            this.currentPose.posZ = 0;
            this.currentPose.motionMode = '3dof';
          }
        }

        const parallaxScale = this.sensitivity * 8.0;
        this.smoothX = -this.currentPose.yaw * parallaxScale * (this.invertYaw ? -1 : 1);
        this.smoothY = -this.currentPose.pitch * parallaxScale * (this.invertPitch ? -1 : 1);

        // Só avisa os ouvintes (e, com isso, o React) quando a pose mudou de verdade:
        // com o aparelho parado isso evita re-renderizar a interface 60x por segundo.
        const p = this.currentPose;
        const sig = `${(p.yaw * 20) | 0}|${(p.pitch * 20) | 0}|${(p.roll * 20) | 0}|${(p.posX * 1000) | 0}|${(p.posY * 1000) | 0}|${(p.posZ * 1000) | 0}|${p.motionMode}|${p.isAvailable}`;
        if (sig !== lastSig) {
          lastSig = sig;
          const currentOffset = this.getCurrentOffset();
          this.listeners.forEach((listener) => listener(currentOffset, this.currentPose));
        }
      }

      this.animationFrameId = requestAnimationFrame(loop);
    };

    this.animationFrameId = requestAnimationFrame(loop);
  }
}

export const gyroscopeSystem = GyroscopeSystem.getInstance();
