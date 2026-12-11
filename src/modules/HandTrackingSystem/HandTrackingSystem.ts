import { HandTrackingData, GestureType, GestureEvent, Point3D, FingerJoints } from '../../types';

type HandTrackingListener = (data: HandTrackingData | null) => void;
type GestureListener = (event: GestureEvent) => void;

/**
 * Função que desenha o esqueleto grosso da mão para gerar a máscara (Aura Neon Ciano)
 */
export function desenharEsqueletoGrosso(ctx: CanvasRenderingContext2D, landmarks: any[], w: number, h: number) {
  const getPt = (idx: number) => ({ x: landmarks[idx].x * w, y: landmarks[idx].y * h });

  ctx.beginPath();
  
  // Polegar
  ctx.moveTo(getPt(0).x, getPt(0).y);
  [1, 2, 3, 4].forEach(i => ctx.lineTo(getPt(i).x, getPt(i).y));
  // Indicador
  ctx.moveTo(getPt(0).x, getPt(0).y);
  [5, 6, 7, 8].forEach(i => ctx.lineTo(getPt(i).x, getPt(i).y));
  // Médio
  ctx.moveTo(getPt(9).x, getPt(9).y);
  [10, 11, 12].forEach(i => ctx.lineTo(getPt(i).x, getPt(i).y));
  // Anelar
  ctx.moveTo(getPt(13).x, getPt(13).y);
  [14, 15, 16].forEach(i => ctx.lineTo(getPt(i).x, getPt(i).y));
  // Mínimo
  ctx.moveTo(getPt(0).x, getPt(0).y);
  [17, 18, 19, 20].forEach(i => ctx.lineTo(getPt(i).x, getPt(i).y));

  // Fechando a palma para não ficar oca
  ctx.moveTo(getPt(5).x, getPt(5).y);
  ctx.lineTo(getPt(9).x, getPt(9).y);
  ctx.lineTo(getPt(13).x, getPt(13).y);
  ctx.lineTo(getPt(17).x, getPt(17).y);
  ctx.lineTo(getPt(0).x, getPt(0).y);

  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.stroke();
}

/**
 * HandTrackingSystem
 * 
 * Modular architectural core for UbuntuRM Mixed Reality.
 * Prepared to receive real-time camera frames and hand landmarks (palm, fingers, joints)
 * from vision models (MediaPipe Hands / Android CameraX / ML Kit / WebCam).
 */
export class HandTrackingSystem {
  private static instance: HandTrackingSystem;
  private listeners: Set<HandTrackingListener> = new Set();
  private gestureListeners: Set<GestureListener> = new Set();
  private currentData: HandTrackingData | null = null;
  private isProcessing: boolean = false;
  private videoElement: HTMLVideoElement | null = null;
  private canvasElement: HTMLCanvasElement | null = null;
  private canvasCtx: CanvasRenderingContext2D | null = null;
  private registeredCanvases: Set<HTMLCanvasElement> = new Set();
  private offscreenCanvas: HTMLCanvasElement | null = null;
  private offCtx: CanvasRenderingContext2D | null = null;
  private hands: any = null;
  private isProcessingFrame: boolean = false;
  private animationFrameId: number | null = null;
  private simulationActive: boolean = false;
  private simulatedTarget = { x: 0.5, y: 0.5 };
  private currentGesture: GestureType = 'none';

  private constructor() {
    // Initialized modular core
    if (typeof document !== 'undefined') {
      this.offscreenCanvas = document.createElement('canvas');
      this.offCtx = this.offscreenCanvas.getContext('2d');
    }
  }

  public static getInstance(): HandTrackingSystem {
    if (!HandTrackingSystem.instance) {
      HandTrackingSystem.instance = new HandTrackingSystem();
    }
    return HandTrackingSystem.instance;
  }

  public bindVideoSource(video: HTMLVideoElement) {
    this.videoElement = video;
    video.addEventListener('loadedmetadata', () => {
      this.syncCanvasResolution();
    });
    this.syncCanvasResolution();
    this.initMediaPipeHands();
  }

  public bindCanvas(canvas: HTMLCanvasElement): () => void {
    this.registeredCanvases.add(canvas);
    this.canvasElement = canvas;
    this.canvasCtx = canvas.getContext('2d');
    if (!this.offscreenCanvas && typeof document !== 'undefined') {
      this.offscreenCanvas = document.createElement('canvas');
      this.offCtx = this.offscreenCanvas.getContext('2d');
    }
    this.syncCanvasResolution();
    this.initMediaPipeHands();
    return () => this.unbindCanvas(canvas);
  }

  public unbindCanvas(canvas: HTMLCanvasElement) {
    this.registeredCanvases.delete(canvas);
    if (this.canvasElement === canvas) {
      const next = this.registeredCanvases.values().next().value || null;
      this.canvasElement = next;
      this.canvasCtx = next ? next.getContext('2d') : null;
    }
  }

  public syncCanvasResolution() {
    const defaultW = this.videoElement?.videoWidth || (typeof window !== 'undefined' ? window.innerWidth : 1280);
    const defaultH = this.videoElement?.videoHeight || (typeof window !== 'undefined' ? window.innerHeight : 720);

    for (const canvas of this.registeredCanvases) {
      const parent = canvas.parentElement;
      if (parent) {
        const rect = parent.getBoundingClientRect();
        canvas.width = Math.round(rect.width) || defaultW;
        canvas.height = Math.round(rect.height) || defaultH;
      } else {
        canvas.width = defaultW;
        canvas.height = defaultH;
      }
    }

    if (this.offscreenCanvas) {
      this.offscreenCanvas.width = defaultW;
      this.offscreenCanvas.height = defaultH;
    }
  }

  /**
   * Configuração do MediaPipe Hands com o modelo de Aura Neon Ciano
   */
  public initMediaPipeHands() {
    if (typeof window === 'undefined') return;
    const HandsConstructor = (window as any).Hands;
    if (!HandsConstructor) {
      // Re-tentar quando os scripts do CDN carregarem
      setTimeout(() => this.initMediaPipeHands(), 250);
      return;
    }

    if (this.hands) return;

    const hands = new HandsConstructor({
      locateFile: (file: string) => `/mediapipe/hands/${file}`
    });

    hands.setOptions({
      maxNumHands: 2, // Garante suporte a 2 mãos simultâneas
      // 0 = modelo "lite": ~2x mais rápido em celulares intermediários, com precisão
      // suficiente para pinça/ponteiro. Use 1 apenas em aparelhos topo de linha.
      modelComplexity: 0,
      minDetectionConfidence: 0.6,
      minTrackingConfidence: 0.6
    });

    hands.onResults((results: any) => {
      const activeCanvases = this.registeredCanvases.size > 0
        ? Array.from(this.registeredCanvases)
        : (this.canvasElement ? [this.canvasElement] : []);

      if (activeCanvases.length === 0) return;

      for (const c of activeCanvases) {
        const ctx = c.getContext('2d');
        if (ctx) {
          ctx.clearRect(0, 0, c.width, c.height);
        }
      }

      if (results.multiHandLandmarks && results.multiHandLandmarks.length > 0) {
        for (const landmarks of results.multiHandLandmarks) {
          // Alimenta a arquitetura do UbuntuRM com as coordenadas reais
          this.ingestRawLandmarks(landmarks, 0.95);

          for (const c of activeCanvases) {
            const ctx = c.getContext('2d');
            if (!ctx) continue;
            const w = c.width;
            const h = c.height;

            // Calcula a distância da mão para a câmera para adaptar a espessura das linhas automaticamente
            const dx = (landmarks[9].x - landmarks[0].x) * w;
            const dy = (landmarks[9].y - landmarks[0].y) * h;
            const handScale = Math.sqrt(dx * dx + dy * dy); 
            
            const espessuraExterna = handScale * 0.35; // Espessura total do "dedo"
            const espessuraInterna = handScale * 0.31; // Área apagada (o que sobra é o contorno neon)

            // --- PASSO 1: CRIANDO O CONTORNO (NO CANVAS OCULTO) ---
            if (this.offCtx && this.offscreenCanvas) {
              if (this.offscreenCanvas.width !== w || this.offscreenCanvas.height !== h) {
                this.offscreenCanvas.width = w;
                this.offscreenCanvas.height = h;
              }
              this.offCtx.clearRect(0, 0, w, h);

              // 1.1 Desenha o corpo da mão cheio em Branco (Núcleo)
              this.offCtx.globalCompositeOperation = 'source-over';
              this.offCtx.strokeStyle = '#FFFFFF';
              this.offCtx.lineWidth = espessuraExterna;
              desenharEsqueletoGrosso(this.offCtx, landmarks, w, h);

              // 1.2 "Apaga" o miolo da mão, deixando APENAS as bordas externas (Estilo Aura)
              this.offCtx.globalCompositeOperation = 'destination-out';
              this.offCtx.strokeStyle = '#000000'; // Cor não importa, ele apaga
              this.offCtx.lineWidth = espessuraInterna;
              desenharEsqueletoGrosso(this.offCtx, landmarks, w, h);
            }

            // --- PASSO 2: PASSANDO PARA A TELA PRINCIPAL COM EFEITO NEON ---
            ctx.save();
            ctx.shadowColor = '#00E5FF';
            ctx.shadowBlur = handScale * 0.15;
            if (this.offscreenCanvas) {
              ctx.drawImage(this.offscreenCanvas, 0, 0);
            }
            
            // --- PASSO 3: DESENHANDO LINHAS DA PALMA ---
            ctx.shadowBlur = handScale * 0.08;
            ctx.strokeStyle = 'rgba(255, 255, 255, 0.9)'; // Branco transparente
            ctx.lineWidth = handScale * 0.02; // Linha bem fininha
            ctx.lineCap = 'round';
            ctx.beginPath();
            
            // Linha Tenar (Curva do polegar)
            const pBase = { x: landmarks[0].x * w, y: landmarks[0].y * h };
            const pIndicador = { x: landmarks[5].x * w, y: landmarks[5].y * h };
            const pPolegarBase = { x: landmarks[2].x * w, y: landmarks[2].y * h };
            
            // Desenha uma curva natural entre o indicador, polegar e pulso
            ctx.moveTo(pIndicador.x, pIndicador.y);
            const cpX = pPolegarBase.x;
            const cpY = pPolegarBase.y + (pBase.y - pPolegarBase.y) * 0.5;
            ctx.quadraticCurveTo(cpX, cpY, pBase.x, pBase.y);
            
            ctx.stroke();
            ctx.restore();

            // Desenha ponto focal de pinça neon se indicador e polegar estiverem juntos
            const dxTip = (landmarks[4].x - landmarks[8].x) * w;
            const dyTip = (landmarks[4].y - landmarks[8].y) * h;
            const tipDist = Math.sqrt(dxTip * dxTip + dyTip * dyTip);
            if (tipDist < handScale * 0.4 || tipDist < w * 0.085) {
              const pMidX = (landmarks[4].x + landmarks[8].x) * 0.5 * w;
              const pMidY = (landmarks[4].y + landmarks[8].y) * 0.5 * h;
              ctx.save();
              ctx.shadowColor = '#00E5FF';
              ctx.shadowBlur = handScale * 0.25;
              ctx.strokeStyle = '#00E5FF';
              ctx.fillStyle = 'rgba(0, 229, 255, 0.45)';
              ctx.lineWidth = 3;
              ctx.beginPath();
              ctx.arc(pMidX, pMidY, Math.max(8, handScale * 0.1), 0, Math.PI * 2);
              ctx.stroke();
              ctx.fill();
              ctx.restore();
            }
          }
        }
      }
    });

    this.hands = hands;
  }

  public subscribe(listener: HandTrackingListener): () => void {
    this.listeners.add(listener);
    if (this.currentData) {
      listener(this.currentData);
    }
    return () => this.listeners.delete(listener);
  }

  public onGesture(listener: GestureListener): () => void {
    this.gestureListeners.add(listener);
    return () => this.gestureListeners.delete(listener);
  }

  public start() {
    if (this.isProcessing) return;
    this.isProcessing = true;
    this.initMediaPipeHands();
    this.loop();
  }

  public stop() {
    this.isProcessing = false;
    if (this.animationFrameId !== null) {
      cancelAnimationFrame(this.animationFrameId);
      this.animationFrameId = null;
    }
  }

  /**
   * External ingestion point: Call this when real vision models or Android Camera pipelines
   * output detected hand coordinates.
   */
  public ingestRawLandmarks(landmarks: Point3D[], confidence = 0.9) {
    if (!landmarks || landmarks.length < 21) {
      this.updateState(null);
      return;
    }

    const wrist = landmarks[0];
    const indexTip = landmarks[8];
    const thumbTip = landmarks[4];
    const middleTip = landmarks[12];
    const ringTip = landmarks[16];
    const pinkyTip = landmarks[20];

    // Compute pinch distance between thumb and index tips
    const dx = thumbTip.x - indexTip.x;
    const dy = thumbTip.y - indexTip.y;
    const dist2D = Math.hypot(dx, dy);
    const dz = (thumbTip.z || 0) - (indexTip.z || 0);
    const pinchDistance = Math.sqrt(dx * dx + dy * dy + (dz * 0.4) * (dz * 0.4));
    const isPinching = pinchDistance < 0.08 || dist2D < 0.075;

    const pinchCenter: Point3D = {
      x: (thumbTip.x + indexTip.x) / 2,
      y: (thumbTip.y + indexTip.y) / 2,
      z: ((thumbTip.z || 0) + (indexTip.z || 0)) / 2,
    };

    // Detect open palm vs fist
    const isFist = [indexTip, middleTip, ringTip, pinkyTip].every(
      tip => tip.y > landmarks[9].y // Tips curled below middle MCP
    );
    const isOpenPalm = !isFist && !isPinching;
    const isPointing = !isFist && !isPinching && indexTip.y < landmarks[5].y && middleTip.y > landmarks[9].y;

    const data: HandTrackingData = {
      hand: 'detected',
      confidence,
      state: 'tracking',
      palm: {
        center: {
          x: (wrist.x + landmarks[9].x) / 2,
          y: (wrist.y + landmarks[9].y) / 2,
          z: (wrist.z + landmarks[9].z) / 2,
        },
        normal: { x: 0, y: 0, z: -1 },
        width: Math.abs(landmarks[17].x - landmarks[5].x),
        rotation: { roll: 0, pitch: 0, yaw: 0 },
      },
      fingers: {
        thumb: this.createFinger(landmarks[1], landmarks[2], landmarks[3], landmarks[4]),
        index: this.createFinger(landmarks[5], landmarks[6], landmarks[7], landmarks[8]),
        middle: this.createFinger(landmarks[9], landmarks[10], landmarks[11], landmarks[12]),
        ring: this.createFinger(landmarks[13], landmarks[14], landmarks[15], landmarks[16]),
        pinky: this.createFinger(landmarks[17], landmarks[18], landmarks[19], landmarks[20]),
      },
      pinchDistance,
      isPinching,
      pinchCenter,
      isFist,
      isOpenPalm,
      isPointing,
    };

    this.updateState(data);
    this.detectAndEmitGestures(data);
  }

  private createFinger(mcp: Point3D, pip: Point3D, dip: Point3D, tip: Point3D): FingerJoints {
    const isExtended = tip.y < pip.y;
    return {
      mcp,
      pip,
      dip,
      tip,
      isExtended,
      curlRatio: isExtended ? 0.1 : 0.9,
    };
  }

  /**
   * Calibration / Interactive simulator for hand tracking.
   * Allows testing MR window interactions with spatial pinch, point, and palm gestures
   * even before full hardware model weights finish loading or on devices without vision pipeline.
   */
  public updateInteractivePointer(xNorm: number, yNorm: number, isPinch = false) {
    this.simulationActive = true;
    this.simulatedTarget = { x: xNorm, y: yNorm };

    const thumbTip: Point3D = {
      x: isPinch ? xNorm : xNorm + 0.04,
      y: isPinch ? yNorm : yNorm + 0.04,
      z: 0.2,
    };
    const indexTip: Point3D = {
      x: xNorm,
      y: yNorm,
      z: 0.2,
    };

    const simulatedData: HandTrackingData = {
      hand: 'detected',
      confidence: 0.95,
      state: 'tracking',
      palm: {
        center: { x: xNorm, y: yNorm + 0.1, z: 0.3 },
        normal: { x: 0, y: 0, z: -1 },
        width: 0.15,
        rotation: { roll: 0, pitch: 0, yaw: 0 },
      },
      fingers: {
        thumb: { tip: thumbTip, dip: thumbTip, pip: thumbTip, mcp: thumbTip, isExtended: true, curlRatio: 0.2 },
        index: { tip: indexTip, dip: indexTip, pip: indexTip, mcp: indexTip, isExtended: true, curlRatio: 0.1 },
        middle: { tip: { x: xNorm + 0.03, y: yNorm - 0.05, z: 0.2 }, dip: indexTip, pip: indexTip, mcp: indexTip, isExtended: !isPinch, curlRatio: isPinch ? 0.8 : 0.1 },
        ring: { tip: { x: xNorm + 0.06, y: yNorm - 0.04, z: 0.2 }, dip: indexTip, pip: indexTip, mcp: indexTip, isExtended: !isPinch, curlRatio: isPinch ? 0.8 : 0.1 },
        pinky: { tip: { x: xNorm + 0.09, y: yNorm - 0.02, z: 0.2 }, dip: indexTip, pip: indexTip, mcp: indexTip, isExtended: !isPinch, curlRatio: isPinch ? 0.8 : 0.1 },
      },
      pinchDistance: isPinch ? 0.02 : 0.12,
      isPinching: isPinch,
      pinchCenter: {
        x: (thumbTip.x + indexTip.x) / 2,
        y: (thumbTip.y + indexTip.y) / 2,
        z: 0.2,
      },
      isFist: false,
      isOpenPalm: !isPinch,
      isPointing: isPinch,
    };

    this.updateState(simulatedData);
    this.detectAndEmitGestures(simulatedData);
  }

  public isSimulatedActive(): boolean {
    return this.simulationActive;
  }

  public clearInteractivePointer() {
    this.simulationActive = false;
    this.updateState(null);
  }

  private updateState(data: HandTrackingData | null) {
    this.currentData = data;
    this.listeners.forEach((listener) => listener(data));
  }

  private detectAndEmitGestures(data: HandTrackingData) {
    let detected: GestureType = 'none';

    if (data.isPinching) {
      detected = 'pinch_tap';
    } else if (data.isFist) {
      detected = 'fist_grab';
    } else if (data.isOpenPalm) {
      detected = 'open_palm';
    } else if (data.isPointing) {
      detected = 'point_hover';
    }

    if (detected !== this.currentGesture && detected !== 'none') {
      this.currentGesture = detected;
      const event: GestureEvent = {
        type: detected,
        screenPosition: {
          x: data.fingers.index.tip.x * (typeof window !== 'undefined' ? window.innerWidth : 1000),
          y: data.fingers.index.tip.y * (typeof window !== 'undefined' ? window.innerHeight : 600),
        },
        confidence: data.confidence,
        timestamp: Date.now(),
      };
      this.gestureListeners.forEach((listener) => listener(event));
    } else if (detected === 'none') {
      this.currentGesture = 'none';
    }
  }

  /** Intervalo mínimo entre inferências (ms). ~30 fps poupa CPU/GPU e bateria sem perder fluidez. */
  private static readonly MIN_FRAME_INTERVAL_MS = 33;
  private lastInferenceAt = 0;

  private loop = async (now: number = performance.now()) => {
    if (!this.isProcessing) return;

    // Processamento de frame via MediaPipe Hands (limitado a ~30 fps)
    if (
      this.hands &&
      this.videoElement &&
      !this.videoElement.paused &&
      !this.videoElement.ended &&
      this.videoElement.readyState >= 2 &&
      !this.isProcessingFrame &&
      now - this.lastInferenceAt >= HandTrackingSystem.MIN_FRAME_INTERVAL_MS
    ) {
      this.lastInferenceAt = now;
      this.isProcessingFrame = true;
      try {
        await this.hands.send({ image: this.videoElement });
      } catch (err) {
        // frame desconsiderado se ocupado
      } finally {
        this.isProcessingFrame = false;
      }
    }

    this.animationFrameId = requestAnimationFrame(this.loop);
  };
}

export const handTrackingSystem = HandTrackingSystem.getInstance();
