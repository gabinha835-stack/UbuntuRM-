/**
 * Gabi6DOF.ts
 *
 * Motor de pose 6DoF do UbuntuRM, baseado no módulo "Gabi6DOF" (init / update / close),
 * mas feito para rodar dentro do app web/WebView — sem ARCore.
 *
 * Por que não ARCore: o ARCore toma a câmera do aparelho para si, e o UbuntuRM já usa a
 * câmera (fundo de Realidade Mista + MediaPipe Hands). Além disso o ARCore não é garantido
 * em aparelhos como o Moto G20.
 *
 * Como funciona (6DoF por sensores, "inertial-only"):
 * - Rotação (3DoF): vem do motor único UbuntuRM3DoF (DeviceOrientationEvent).
 * - Translação (X, Y, Z): aceleração linear do DeviceMotionEvent, girada para o referencial
 *   do mundo e integrada duas vezes, com:
 *     * zona morta contra ruído do sensor,
 *     * atrito na velocidade (a deriva não explode),
 *     * ZUPT (zero-velocity update): parado => velocidade = 0,
 *     * limite de ±1,5 m no espaço.
 *
 * LIMITAÇÃO IMPORTANTE: sem câmera, a posição deriva com o tempo. Serve para movimentos
 * curtos e pequenos (inclinar o corpo, dar um passo) e é recentralizada com recenter().
 * Para posição absoluta de verdade seria preciso rastreamento visual-inercial.
 *
 * Convenção de saída (igual a three.js): X = direita, Y = cima, Z = para trás
 * (andar para a frente diminui Z). Posição em metros, quaternion [x, y, z, w].
 */

import { ubuntuRM3DoF } from './UbuntuRM3DoF';

export type Gabi6DOFTrackingState = 'stopped' | 'waiting' | 'orientation_only' | 'tracking';

export type Gabi6DOFPose = {
  /** [x, y, z] em metros */
  position: [number, number, number];
  /** [x, y, z, w] */
  rotation: [number, number, number, number];
  state: Gabi6DOFTrackingState;
};

const G = 9.80665;
const DEG = Math.PI / 180;

/** Matriz 3x3 em linha: [r00,r01,r02,r10,r11,r12,r20,r21,r22] */
export type Mat3 = [number, number, number, number, number, number, number, number, number];

/**
 * Converte alpha/beta/gamma (graus, padrão W3C: Z-X'-Y'') na matriz que leva
 * vetores do referencial do aparelho para o da Terra (x = leste, y = norte, z = cima).
 */
export function deviceToEarthMatrix(alphaDeg: number, betaDeg: number, gammaDeg: number): Mat3 {
  const a = alphaDeg * DEG;
  const b = betaDeg * DEG;
  const g = gammaDeg * DEG;
  const cA = Math.cos(a), sA = Math.sin(a);
  const cB = Math.cos(b), sB = Math.sin(b);
  const cG = Math.cos(g), sG = Math.sin(g);
  return [
    cA * cG - sA * sB * sG, -cB * sA, cG * sA * sB + cA * sG,
    cG * sA + cA * sB * sG, cA * cB, sA * sG - cA * cG * sB,
    -cB * sG, sB, cB * cG,
  ];
}

export function mulMat3Vec(m: Mat3, v: [number, number, number]): [number, number, number] {
  return [
    m[0] * v[0] + m[1] * v[1] + m[2] * v[2],
    m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
    m[6] * v[0] + m[7] * v[1] + m[8] * v[2],
  ];
}

/** Direção (rad, horário a partir do norte) para onde a câmera traseira aponta. */
export function cameraHeading(m: Mat3): number {
  // Câmera traseira = -Z do aparelho.
  let fx = -m[2];
  let fy = -m[5];
  if (Math.hypot(fx, fy) < 0.3) {
    // Aparelho quase deitado: usa o "topo" do aparelho (+Y).
    fx = m[1];
    fy = m[4];
  }
  return Math.atan2(fx, fy);
}

/** Quaternion a partir de yaw/pitch/roll (graus), ordem YXZ como three.js. */
export function quaternionFromYawPitchRoll(yawDeg: number, pitchDeg: number, rollDeg: number): [number, number, number, number] {
  // Yaw positivo = girar para a direita => rotação negativa em torno de Y (para cima).
  const y = -yawDeg * DEG * 0.5;
  const x = pitchDeg * DEG * 0.5;
  const z = -rollDeg * DEG * 0.5;
  const c1 = Math.cos(x), s1 = Math.sin(x);
  const c2 = Math.cos(y), s2 = Math.sin(y);
  const c3 = Math.cos(z), s3 = Math.sin(z);
  return [
    s1 * c2 * c3 + c1 * s2 * s3,
    c1 * s2 * c3 - s1 * c2 * s3,
    c1 * c2 * s3 - s1 * s2 * c3,
    c1 * c2 * c3 + s1 * s2 * s3,
  ];
}

export interface Gabi6DOFFilterOptions {
  /** Aceleração (m/s²) abaixo da qual é considerada ruído. */
  deadband: number;
  /** Constante de tempo (s) do atrito aplicado à velocidade. */
  velocityDecay: number;
  /** Tempo (s) parado para disparar o ZUPT. */
  zuptTime: number;
  /** Limite de |aceleração| (m/s²) para considerar "parado". */
  stillAccel: number;
  /** Limite de rotação (graus/s) para considerar "parado". */
  stillRotation: number;
  /** Limite de posição em metros em cada eixo. */
  maxRange: number;
  /** Aceleração máxima plausível (m/s²); acima disso a amostra é descartada. */
  maxAccel: number;
}

export const DEFAULT_FILTER_OPTIONS: Gabi6DOFFilterOptions = {
  deadband: 0.12,
  velocityDecay: 4.0,
  zuptTime: 0.25,
  stillAccel: 0.35,
  stillRotation: 12,
  maxRange: 1.5,
  maxAccel: 25,
};

/**
 * Parte pura (sem DOM) do 6DoF: integra aceleração linear no referencial do mundo.
 * Fica separada para poder ser testada em Node.
 */
export class Gabi6DOFFilter {
  public px = 0;
  public py = 0;
  public pz = 0;
  public vx = 0;
  public vy = 0;
  public vz = 0;
  private stillFor = 0;
  /** Viés estimado do acelerômetro (referencial da Terra) enquanto parado. */
  private bx = 0;
  private by = 0;
  private bz = 0;
  private opts: Gabi6DOFFilterOptions;

  constructor(opts: Partial<Gabi6DOFFilterOptions> = {}) {
    this.opts = { ...DEFAULT_FILTER_OPTIONS, ...opts };
  }

  public reset() {
    this.px = this.py = this.pz = 0;
    this.vx = this.vy = this.vz = 0;
    this.stillFor = 0;
    this.bx = this.by = this.bz = 0;
  }

  /**
   * @param dt passo em segundos
   * @param ax aceleração linear no mundo (direita), m/s²
   * @param ay aceleração linear no mundo (cima), m/s²
   * @param az aceleração linear no mundo (trás), m/s²
   * @param rotationRate velocidade de rotação em graus/s (0 se desconhecida)
   */
  public step(dt: number, ax: number, ay: number, az: number, rotationRate = 0): boolean {
    if (!(dt > 0) || dt > 0.1) return false;
    const o = this.opts;

    const mag = Math.hypot(ax - this.bx, ay - this.by, az - this.bz);
    if (!Number.isFinite(mag) || mag > o.maxAccel) return false;

    const still = mag < o.stillAccel && rotationRate < o.stillRotation;
    this.stillFor = still ? this.stillFor + dt : 0;

    if (this.stillFor >= o.zuptTime) {
      // ZUPT: aparelho parado => velocidade zero (impede deriva infinita).
      this.vx = this.vy = this.vz = 0;
      // Só aprende o viés do acelerômetro depois de parado de verdade, para não
      // "comer" o começo de um movimento lento.
      const k = Math.min(1, dt / 0.5);
      this.bx += (ax - this.bx) * k;
      this.by += (ay - this.by) * k;
      this.bz += (az - this.bz) * k;
      return true;
    }

    let cx = ax - this.bx;
    let cy = ay - this.by;
    let cz = az - this.bz;
    if (Math.abs(cx) < o.deadband) cx = 0;
    if (Math.abs(cy) < o.deadband) cy = 0;
    if (Math.abs(cz) < o.deadband) cz = 0;

    this.vx += cx * dt;
    this.vy += cy * dt;
    this.vz += cz * dt;

    const decay = Math.exp(-dt / o.velocityDecay);
    this.vx *= decay;
    this.vy *= decay;
    this.vz *= decay;

    const r = o.maxRange;
    this.px = clamp(this.px + this.vx * dt, -r, r);
    this.py = clamp(this.py + this.vy * dt, -r, r);
    this.pz = clamp(this.pz + this.vz * dt, -r, r);
    if (Math.abs(this.px) >= r) this.vx = 0;
    if (Math.abs(this.py) >= r) this.vy = 0;
    if (Math.abs(this.pz) >= r) this.vz = 0;
    return true;
  }
}

function clamp(v: number, lo: number, hi: number): number {
  return v < lo ? lo : v > hi ? hi : v;
}

/**
 * Ligação do filtro com os sensores do navegador / WebView.
 * Mesma ideia do módulo original: initialize() -> update() -> close().
 */
export class Gabi6DOF {
  private filter = new Gabi6DOFFilter();
  private running = false;
  private lastTs = 0;
  private lastMotionAt = 0;
  private heading0: number | null = null;
  private baseKey = '';
  private unsubOrientation: (() => void) | null = null;
  private bound = (e: DeviceMotionEvent) => this.onMotion(e);
  private poseCache: Gabi6DOFPose = { position: [0, 0, 0], rotation: [0, 0, 0, 1], state: 'stopped' };

  /** Pede permissão (iOS) e começa a ouvir o DeviceMotionEvent. Chamar a partir de um gesto do usuário. */
  public async initialize(): Promise<boolean> {
    if (typeof window === 'undefined' || !('DeviceMotionEvent' in window)) return false;
    if (this.running) return true;

    const DME = (window as any).DeviceMotionEvent;
    if (DME && typeof DME.requestPermission === 'function') {
      try {
        const res = await DME.requestPermission();
        if (res !== 'granted') return false;
      } catch {
        return false;
      }
    }

    this.filter.reset();
    this.heading0 = null;
    this.lastTs = 0;
    window.addEventListener('devicemotion', this.bound);
    // O recenter do 3DoF (botão "Recentralizar") também recentraliza a posição.
    this.unsubOrientation = ubuntuRM3DoF.subscribe((s) => {
      const key = `${s.baseAlpha}|${s.baseBeta}|${s.baseGamma}`;
      if (this.baseKey && key !== this.baseKey) this.recenter();
      this.baseKey = key;
    });
    this.running = true;
    return true;
  }

  public close() {
    if (typeof window !== 'undefined') window.removeEventListener('devicemotion', this.bound);
    this.unsubOrientation?.();
    this.unsubOrientation = null;
    this.running = false;
    this.filter.reset();
    this.heading0 = null;
  }

  /** Posição e orientação do momento (equivalente ao update() do módulo original). */
  public update(withRotation = false): Gabi6DOFPose {
    const state = this.getState();
    const f = this.filter;
    const p = this.poseCache;
    p.position[0] = f.px;
    p.position[1] = f.py;
    p.position[2] = f.pz;
    if (withRotation) {
      p.rotation = quaternionFromYawPitchRoll(ubuntuRM3DoF.yaw, ubuntuRM3DoF.pitch, ubuntuRM3DoF.roll);
    }
    p.state = state;
    return p;
  }

  /** Zera posição/velocidade e usa a direção atual da câmera como "frente". */
  public recenter() {
    this.filter.reset();
    this.heading0 = null; // recapturado na próxima amostra
  }

  public getState(): Gabi6DOFTrackingState {
    if (!this.running) return 'stopped';
    if (!ubuntuRM3DoF.isReceiving) return 'waiting';
    const fresh = performance.now() - this.lastMotionAt < 500;
    return fresh ? 'tracking' : 'orientation_only';
  }

  public get isTracking(): boolean {
    return this.getState() === 'tracking';
  }

  private onMotion(e: DeviceMotionEvent) {
    const now = performance.now();
    const dt = this.lastTs ? (now - this.lastTs) / 1000 : 0;
    this.lastTs = now;
    this.lastMotionAt = now;
    if (dt <= 0 || !ubuntuRM3DoF.isReceiving) return;

    const R = deviceToEarthMatrix(ubuntuRM3DoF.rawAlpha, ubuntuRM3DoF.rawBeta, ubuntuRM3DoF.rawGamma);
    if (this.heading0 === null) this.heading0 = cameraHeading(R);

    // Aceleração linear no referencial do aparelho.
    let a: [number, number, number] | null = null;
    const lin = e.acceleration;
    if (lin && lin.x !== null && lin.y !== null && lin.z !== null) {
      a = [lin.x, lin.y, lin.z];
    } else {
      const g = e.accelerationIncludingGravity;
      if (g && g.x !== null && g.y !== null && g.z !== null) {
        // Tira a gravidade usando a orientação: no aparelho, g_dev = R^T * (0, 0, G).
        a = [g.x - R[6] * G, g.y - R[7] * G, g.z - R[8] * G];
      }
    }
    if (!a) return;

    // Para o mundo (leste, norte, cima) e depois para o referencial recentralizado.
    const [ex, en, eu] = mulMat3Vec(R, a);
    const h = this.heading0;
    const sinH = Math.sin(h), cosH = Math.cos(h);
    const right = ex * cosH - en * sinH; // componente na direção "direita" do usuário
    const fwd = ex * sinH + en * cosH; // componente para a frente

    const rr = e.rotationRate;
    const rotRate = rr ? Math.hypot(rr.alpha ?? 0, rr.beta ?? 0, rr.gamma ?? 0) : 0;
    this.filter.step(dt, right, eu, -fwd, rotRate);
  }
}

export const gabi6dof = new Gabi6DOF();

// Liga o 6DoF sempre que o usuário ativa os sensores (qualquer botão "ATIVAR 3DoF").
if (typeof window !== 'undefined') {
  window.addEventListener('ubunturm:sensors-activating', () => {
    void gabi6dof.initialize();
  });
}
