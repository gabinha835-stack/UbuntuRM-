export type WindowId =
  | 'home'
  | 'apps'
  | 'windows'
  | 'files'
  | 'games'
  | 'settings'
  | 'terminal'
  | 'camera_info'
  | 'cardboard';

export interface WorldAnchor {
  yaw: number; // Azimuth angle (degrees) in physical room when placed
  pitch: number; // Elevation angle (degrees) in physical room when placed
  roll: number; // Roll angle (degrees) in physical room when placed
  posX?: number; // Physical translation X in meters when placed
  posY?: number; // Physical translation Y in meters when placed
  posZ?: number; // Physical translation Z in meters when placed
  screenX: number; // Screen X (px) when anchored
  screenY: number; // Screen Y (px) when anchored
  isAnchored: boolean; // Whether wall/spatial 6DoF anchoring is actively locking this element
  trackingMode?: '6dof' | '3dof' | 'head_locked'; // 6DoF World-Locked vs 3DoF vs Head-Locked
}

export interface WindowState {
  id: WindowId | string;
  title: string;
  iconName: string;
  isOpen: boolean;
  isMinimized: boolean;
  isMaximized: boolean;
  position: { x: number; y: number };
  size: { width: number; height: number };
  prevPosition?: { x: number; y: number };
  prevSize?: { width: number; height: number };
  zIndex: number;
  worldAnchor?: WorldAnchor;
}

export type MenuCategory =
  | 'HOME'
  | 'APPS'
  | 'GAMES'
  | 'FILES'
  | 'WINDOWS'
  | 'SETTINGS';

export interface Point3D {
  x: number;
  y: number;
  z: number;
}

export interface FingerJoints {
  tip: Point3D;
  dip: Point3D;
  pip: Point3D;
  mcp: Point3D;
  isExtended: boolean;
  curlRatio: number; // 0 (extended) to 1 (fully curled)
}

export interface HandTrackingData {
  hand: 'left' | 'right' | 'detected';
  confidence: number;
  state: 'searching' | 'detected' | 'tracking' | 'lost';
  palm: {
    center: Point3D;
    normal: Point3D;
    width: number;
    rotation: { roll: number; pitch: number; yaw: number };
  };
  fingers: {
    thumb: FingerJoints;
    index: FingerJoints;
    middle: FingerJoints;
    ring: FingerJoints;
    pinky: FingerJoints;
  };
  pinchDistance: number; // between thumb tip & index tip
  isPinching: boolean;
  pinchCenter?: Point3D;
  isFist: boolean;
  isOpenPalm: boolean;
  isPointing: boolean;
}

export type GestureType =
  | 'none'
  | 'point_hover'
  | 'air_click'
  | 'pinch_move'
  | 'pinch_tap'
  | 'fist_grab'
  | 'open_palm'
  | 'swipe_left'
  | 'swipe_right';

export interface GestureEvent {
  type: GestureType;
  screenPosition: { x: number; y: number };
  confidence: number;
  timestamp: number;
  targetElement?: HTMLElement | null;
}

export interface SystemSettings {
  cameraFacing: 'environment' | 'user';
  uiOpacity: number; // 0.3 to 0.95
  glassBlur: boolean;
  accentColor: 'ubuntu_orange' | 'cyan' | 'emerald' | 'purple';
  showHandTrackingHUD: boolean;
  showCameraStats: boolean;
  hapticFeedback: boolean;
  soundEffects: boolean;
  gyroscopeEnabled: boolean;
  gyroscopeSensitivity: number;
  spatialTrackingMode: '6dof' | '3dof' | 'head_locked'; // Modo de rastreamento espacial (6DoF / 3DoF ancorado no mundo vs Preso na Tela)
  splitScreenVR: boolean; // Dividir a tela ao meio (VR / Google Cardboard)
  splitScreenMode: 'halves' | 'stereoscopic'; // Metades da câmera ou estereoscópico
  fisheyeEnabled: boolean; // Efeito olho de peixe na câmera
  fisheyeIntensity: number; // 0.1 a 1.0 (intensidade da curvatura da lente)
  cardboardProfile: any | null; // Perfil óptico do Google Cardboard decodificado

  // Configurações do Air Click (Somente Dedo Indicador)
  airClickDistance: number; // Distância mínima do movimento para frente (ex: 0.045)
  airClickSpeed: number; // Janela máxima de tempo para frente + retorno em ms (ex: 400ms)
  airClickCooldown: number; // Cooldown em ms após o clique (ex: 320ms)
  airClickSensitivity: number; // Multiplicador de sensibilidade (0.5 a 2.0)

  // Configurações do Pinch Move (Pinça: mover/descer página, mover Dock, mover janelas)
  pinchMoveSensitivity: number; // Multiplicador de sensibilidade do arrasto (0.5 a 2.0)
  pinchMoveSmoothing: number; // Fator de amortecimento/estabilização contra tremores (0.1 a 0.9)
}
