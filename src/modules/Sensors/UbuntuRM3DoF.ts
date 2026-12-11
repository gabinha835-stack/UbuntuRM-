/**
 * UbuntuRM3DoF.ts
 * 
 * Motor unificado e exclusivo para captura e processamento de orientação 3DoF
 * (Three Degrees of Freedom) no UbuntuRM.
 * 
 * Responsabilidade ÚNICA:
 * - Escutar DeviceOrientationEvent (uma única fonte de sensor no app)
 * - Gerenciar permissão explícita por clique do usuário ("ATIVAR 3DoF")
 * - Calcular Yaw, Pitch e Roll com diferença angular contínua (wrap 359° -> 0°)
 * - Suavização via angleDifference (evitando saltos bruscos)
 * - Recenter definindo orientação inicial (0, 0, 0) a partir da leitura física
 * - Prover estado e telemetria para o GyroscopeSystem e interface
 */

export function angleDifference(from: number, to: number): number {
  return ((to - from + 540) % 360) - 180;
}

export interface UbuntuRM3DoFState {
  enabled: boolean;
  isListening: boolean;
  isReceiving: boolean;
  isAvailable: boolean;
  isCalibrated: boolean;
  permissionState: 'prompt' | 'granted' | 'denied' | 'unsupported';
  yaw: number;
  pitch: number;
  roll: number;
  rawAlpha: number;
  rawBeta: number;
  rawGamma: number;
  baseAlpha: number;
  baseBeta: number;
  baseGamma: number;
  smoothing: number;
  lastUpdated: number;
}

export interface UbuntuRM3DoFProjection {
  x: number;
  y: number;
  rotateX: number;
  rotateY: number;
  rotateZ: number;
  scale?: number;
  isOffscreen: boolean;
  distanceDegrees: number;
  isAnchored: boolean;
}

export type UbuntuRM3DoFSubscriber = (state: UbuntuRM3DoFState) => void;

declare global {
  interface Window {
    UbuntuRM3DoF?: any;
    ubuntuRM3DoF?: UbuntuRM3DoF;
  }
}

export class UbuntuRM3DoF {
  public enabled: boolean = false;
  public smoothing: number = 0.22;
  public fov: number = 65;

  // Orientação suavizada relativa (graus)
  public yaw: number = 0;
  public pitch: number = 0;
  public roll: number = 0;

  // Valores brutos diretos do sensor
  public rawAlpha: number = 0;
  public rawBeta: number = 0;
  public rawGamma: number = 0;

  // Referência de calibração / Recenter
  public baseAlpha: number = 0;
  public baseBeta: number = 0;
  public baseGamma: number = 0;

  // Flags de controle
  public isListening: boolean = false;
  public isReceiving: boolean = false;
  public isAvailable: boolean = false;
  public isCalibrated: boolean = false;
  public permissionState: 'prompt' | 'granted' | 'denied' | 'unsupported' = 'prompt';
  public lastUpdated: number = 0;

  private _subscribers: Set<UbuntuRM3DoFSubscriber> = new Set();
  private _boundOrientation: (e: DeviceOrientationEvent) => void;
  private _firstReadingResolvers: Array<() => void> = [];

  constructor() {
    this._boundOrientation = this.handleOrientation.bind(this);

    if (typeof window !== 'undefined') {
      if (!('DeviceOrientationEvent' in window)) {
        this.permissionState = 'unsupported';
        this.isAvailable = false;
      } else {
        const DOE = (window as any).DeviceOrientationEvent;
        if (DOE && typeof DOE.requestPermission === 'function') {
          this.permissionState = 'prompt';
        } else {
          // No Android/Chrome comum, a API está disponível diretamente
          this.permissionState = 'prompt'; // Aguarda clique explícito em "ATIVAR 3DoF"
        }
      }
    }
  }

  public isSupported(): boolean {
    return typeof window !== 'undefined' && 'DeviceOrientationEvent' in window;
  }

  /**
   * Ativação iniciada exclusivamente por interação real do usuário ("ATIVAR 3DoF").
   * Segue rigorosamente os 8 passos exigidos:
   * 1. Verifica se DeviceOrientationEvent existe.
   * 2. Se requestPermission existir, executa await requestPermission().
   * 3. Se "granted", inicializa os listeners.
   * 4. Em Android onde requestPermission não existe, inicializa normalmente o DeviceOrientationEvent.
   * 5. Espera a primeira leitura válida do sensor.
   * 6. Usa essa orientação inicial como referência.
   * 7. Executa recenter (0, 0, 0).
   * 8. Marca o 3DoF como ativo.
   */
  public async activate(): Promise<{ success: boolean; message: string }> {
    if (typeof window === 'undefined') {
      return { success: false, message: 'Ambiente não suporta navegador' };
    }

    // Avisa (de forma síncrona, ainda dentro do gesto do usuário) que a ativação começou,
    // para o Gabi6DOF pedir a permissão do DeviceMotion junto com a de orientação.
    window.dispatchEvent(new CustomEvent('ubunturm:sensors-activating'));

    if (!('DeviceOrientationEvent' in window)) {
      this.permissionState = 'unsupported';
      this.isAvailable = false;
      this._notifySubscribers();
      return { success: false, message: 'Sensor de orientação não disponível neste dispositivo' };
    }

    const DOE = (window as any).DeviceOrientationEvent;

    // Passo 2: Se DeviceOrientationEvent.requestPermission existir
    if (DOE && typeof DOE.requestPermission === 'function') {
      try {
        const res = await DOE.requestPermission();
        this.permissionState = res === 'granted' ? 'granted' : 'denied';
        if (res !== 'granted') {
          this._notifySubscribers();
          return { success: false, message: 'Permissão para uso do sensor foi negada' };
        }
      } catch (err: any) {
        this.permissionState = 'denied';
        this._notifySubscribers();
        return { success: false, message: err?.message || 'Erro ao requisitar permissão dos sensores' };
      }
    } else {
      // Passo 4: No Android ou navegadores padrão
      this.permissionState = 'granted';
    }

    this.isAvailable = true;

    // Passo 3: Inicializa os listeners
    this.startListening();

    // Passo 5: Espera a primeira leitura válida do sensor (máximo de 3.5 segundos)
    const gotReading = await this.waitForFirstReading(3500);

    // Passo 6 & 7: Orientação inicial como referência e recenter imediato
    if (gotReading) {
      this.recenter();
    } else {
      // Se não chegar sensor físico (ex: desktop), inicializa base neutra
      this.baseAlpha = 0;
      this.baseBeta = 0;
      this.baseGamma = 0;
      this.isCalibrated = true;
    }

    // Passo 8: Marca o 3DoF como ativo
    this.enabled = true;
    this._notifySubscribers();
    this._dispatchEvents();

    return {
      success: true,
      message: gotReading
        ? '3DoF ativado e calibrado com sucesso!'
        : '3DoF ativado. Aguardando dados do giroscópio...',
    };
  }

  /**
   * Aguarda a primeira leitura real do sensor
   */
  public waitForFirstReading(timeoutMs: number = 3000): Promise<boolean> {
    if (this.isReceiving) {
      return Promise.resolve(true);
    }

    return new Promise((resolve) => {
      let resolved = false;

      const timer = setTimeout(() => {
        if (!resolved) {
          resolved = true;
          resolve(this.isReceiving);
        }
      }, timeoutMs);

      const resolver = () => {
        if (!resolved) {
          resolved = true;
          clearTimeout(timer);
          resolve(true);
        }
      };

      this._firstReadingResolvers.push(resolver);
    });
  }

  public startListening() {
    if (this.isListening || typeof window === 'undefined') return;
    window.addEventListener('deviceorientation', this._boundOrientation, true);
    this.isListening = true;
    this._notifySubscribers();
  }

  public stopListening() {
    if (!this.isListening || typeof window === 'undefined') return;
    window.removeEventListener('deviceorientation', this._boundOrientation, true);
    this.isListening = false;
    this.isReceiving = false;
    this._notifySubscribers();
  }

  /**
   * Recenter: A orientação atual física vira o centro exato (yaw = 0, pitch = 0, roll = 0)
   */
  public recenter() {
    this.baseAlpha = this.rawAlpha;
    this.baseBeta = this.rawBeta;
    this.baseGamma = this.rawGamma;
    this.yaw = 0;
    this.pitch = 0;
    this.roll = 0;
    this.isCalibrated = true;

    this._notifySubscribers();
    this._dispatchEvents();
  }

  public setEnabled(state: boolean) {
    this.enabled = state;
    this._notifySubscribers();
    this._dispatchEvents();
  }

  public setSmoothing(value: number) {
    this.smoothing = Math.max(0.01, Math.min(1.0, value));
    this._notifySubscribers();
  }

  /**
   * Manipulador único de DeviceOrientationEvent
   */
  public handleOrientation(event: DeviceOrientationEvent) {
    if (event.alpha === null && event.beta === null && event.gamma === null) {
      return;
    }

    const alpha = event.alpha ?? 0;
    const beta = event.beta ?? 0;
    const gamma = event.gamma ?? 0;

    this.rawAlpha = alpha;
    this.rawBeta = beta;
    this.rawGamma = gamma;
    this.isReceiving = true;
    this.isAvailable = true;
    this.lastUpdated = Date.now();

    // Notifica quem estiver esperando a primeira leitura
    if (this._firstReadingResolvers.length > 0) {
      const resolvers = [...this._firstReadingResolvers];
      this._firstReadingResolvers = [];
      resolvers.forEach((r) => r());
    }

    // Se ainda não foi calibrado, fixa a base na primeira leitura válida
    if (!this.isCalibrated) {
      this.baseAlpha = alpha;
      this.baseBeta = beta;
      this.baseGamma = gamma;
      this.isCalibrated = true;
    }

    if (!this.enabled) {
      this._notifySubscribers();
      return;
    }

    // Considera rotação de tela do dispositivo (landscape vs portrait)
    const orientationAngle =
      (typeof window !== 'undefined' && window.screen?.orientation?.angle) ||
      (typeof window !== 'undefined' && (window as any).orientation) ||
      0;

    let targetYaw = 0;
    let targetPitch = 0;
    let targetRoll = 0;

    // Yaw relativo exato: angleDifference(baseAlpha, alpha)
    // No centro (alpha == baseAlpha), targetYaw == 0
    const relYaw = angleDifference(this.baseAlpha, alpha);

    if (orientationAngle === 90) {
      // Paisagem para a direita (sentido horário)
      targetYaw = relYaw;
      targetPitch = -(gamma - this.baseGamma);
      targetRoll = beta - this.baseBeta;
    } else if (orientationAngle === 270 || orientationAngle === -90) {
      // Paisagem para a esquerda (sentido anti-horário)
      targetYaw = relYaw;
      targetPitch = gamma - this.baseGamma;
      targetRoll = -(beta - this.baseBeta);
    } else {
      // Retrato padrão (em pé)
      targetYaw = relYaw;
      targetPitch = beta - this.baseBeta;
      targetRoll = gamma - this.baseGamma;
    }

    // Suavização do Yaw com diferença angular circular contínua (359° -> 0°)
    const yawDelta = angleDifference(this.yaw, targetYaw);
    this.yaw = this.normalizeAngle(this.yaw + yawDelta * this.smoothing);

    // Suavização de Pitch e Roll
    this.pitch = this.pitch + (targetPitch - this.pitch) * this.smoothing;
    this.roll = this.roll + (targetRoll - this.roll) * this.smoothing;

    this._notifySubscribers();
    this._dispatchEvents();
  }

  public normalizeAngle(degrees: number): number {
    let angle = degrees % 360;
    if (angle > 180) angle -= 360;
    if (angle < -180) angle += 360;
    return angle;
  }

  private _dispatchEvents() {
    if (typeof window === 'undefined') return;

    const detail: UbuntuRM3DoFState = this.getState();

    try {
      window.dispatchEvent(new CustomEvent('ubunturm:3dof', { detail }));
      window.dispatchEvent(new CustomEvent('3dof-orientation', { detail }));
    } catch {
      // ignore fallback
    }
  }

  private _notifySubscribers() {
    const state = this.getState();
    this._subscribers.forEach((cb) => {
      try {
        cb(state);
      } catch (e) {
        console.error('[UbuntuRM3DoF] Subscriber error:', e);
      }
    });
  }

  public subscribe(callback: UbuntuRM3DoFSubscriber): () => void {
    this._subscribers.add(callback);
    callback(this.getState());
    return () => {
      this._subscribers.delete(callback);
    };
  }

  public getState(): UbuntuRM3DoFState {
    return {
      enabled: this.enabled,
      isListening: this.isListening,
      isReceiving: this.isReceiving,
      isAvailable: this.isAvailable,
      isCalibrated: this.isCalibrated,
      permissionState: this.permissionState,
      yaw: this.yaw,
      pitch: this.pitch,
      roll: this.roll,
      rawAlpha: this.rawAlpha,
      rawBeta: this.rawBeta,
      rawGamma: this.rawGamma,
      baseAlpha: this.baseAlpha,
      baseBeta: this.baseBeta,
      baseGamma: this.baseGamma,
      smoothing: this.smoothing,
      lastUpdated: this.lastUpdated,
    };
  }

  /**
   * Projeção espacial World-Locked 3DoF
   */
  public project(
    anchor: { yaw: number; pitch: number; roll: number; screenX: number; screenY: number; isAnchored: boolean },
    fallbackPos = { x: 0, y: 0 },
    options: { sensitivity?: number; fov?: number } = {}
  ): UbuntuRM3DoFProjection {
    if (!this.enabled || !anchor || !anchor.isAnchored) {
      return {
        x: fallbackPos.x,
        y: fallbackPos.y,
        rotateX: 0,
        rotateY: 0,
        rotateZ: 0,
        isOffscreen: false,
        distanceDegrees: 0,
        isAnchored: !!anchor?.isAnchored,
      };
    }

    const screenW = typeof window !== 'undefined' ? window.innerWidth : 1280;
    const screenH = typeof window !== 'undefined' ? window.innerHeight : 720;
    const sensitivity = options.sensitivity !== undefined ? options.sensitivity : 1.0;
    const fov = options.fov || this.fov;

    const pixelsPerDegree = (screenW / fov) * sensitivity;

    // Diferença angular relativa ao ponto âncora travado no mundo real
    const deltaYaw = angleDifference(anchor.yaw, this.yaw);
    const deltaPitch = this.pitch - anchor.pitch;
    const deltaRoll = angleDifference(anchor.roll, this.roll);

    // World-locking: ao olhar para direita (+deltaYaw), o elemento ancorado na sala desloca para esquerda na tela
    const projectedX = anchor.screenX - deltaYaw * pixelsPerDegree;
    // Ao olhar para cima (+deltaPitch), o elemento ancorado na parede desloca para baixo na tela
    const projectedY = anchor.screenY + deltaPitch * pixelsPerDegree;

    const rotateY = Math.max(-45, Math.min(45, -deltaYaw * 0.65));
    const rotateX = Math.max(-45, Math.min(45, deltaPitch * 0.65));
    const rotateZ = Math.max(-30, Math.min(30, -deltaRoll * 0.45));

    const distanceDegrees = Math.hypot(deltaYaw, deltaPitch);
    const margin = 60;
    const isOffscreen =
      projectedX < -margin ||
      projectedX > screenW + margin ||
      projectedY < -margin ||
      projectedY > screenH + margin;

    return {
      x: projectedX,
      y: projectedY,
      rotateX,
      rotateY,
      rotateZ,
      scale: 1.0,
      isOffscreen,
      distanceDegrees,
      isAnchored: true,
    };
  }
}

export const ubuntuRM3DoF = new UbuntuRM3DoF();

if (typeof window !== 'undefined') {
  window.UbuntuRM3DoF = UbuntuRM3DoF;
  window.ubuntuRM3DoF = ubuntuRM3DoF;
}
