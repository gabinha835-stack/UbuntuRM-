import { Point3D, HandTrackingData } from '../../types';

export type AirClickState =
  | 'idle'
  | 'tracking'
  | 'pushing_forward'
  | 'returning'
  | 'clicked'
  | 'cooldown';

export interface AirClickConfig {
  airClickDistance: number;    // Minimum forward stroke depth threshold (default ~0.04)
  airClickSpeed: number;       // Maximum forward+return duration in ms (default ~420ms)
  airClickCooldown: number;    // Cooldown duration in ms after a click (default ~320ms)
  airClickSensitivity: number; // Multiplier (0.5 - 2.0)
}

export interface AirClickEvent {
  screenX: number;
  screenY: number;
  depthDelta: number;
  durationMs: number;
  timestamp: number;
}

type AirClickListener = (event: AirClickEvent) => void;
type AirClickStateListener = (state: AirClickState, progress: number) => void;

/**
 * AirClickSystem
 * 
 * Implements intentional "Air Click" detection using ONLY the index finger.
 * Thumb DOES NOT participate in this gesture.
 * 
 * Detection cycle:
 * 1. Tracks baseline neutral position of index finger tip.
 * 2. Detects short movement forward towards the screen/camera.
 * 3. Detects return of the index finger back towards neutral.
 * 4. Dispatches EXACTLY ONE click if completed within the speed window.
 * 5. Enforces cooldown and awaits neutral return before re-arming.
 * 
 * Inhibited completely during pinch to prevent conflicts.
 */
export class AirClickSystem {
  private static instance: AirClickSystem;

  private config: AirClickConfig = {
    airClickDistance: 0.038,
    airClickSpeed: 420,
    airClickCooldown: 320,
    airClickSensitivity: 1.0,
  };

  private state: AirClickState = 'idle';
  private baselineZ: number | null = null;
  private baselineX: number | null = null;
  private baselineY: number | null = null;
  private peakZDelta: number = 0;
  private pushStartTime: number = 0;
  private lastClickTime: number = 0;
  private listeners: Set<AirClickListener> = new Set();
  private stateListeners: Set<AirClickStateListener> = new Set();

  private constructor() {}

  public static getInstance(): AirClickSystem {
    if (!AirClickSystem.instance) {
      AirClickSystem.instance = new AirClickSystem();
    }
    return AirClickSystem.instance;
  }

  public updateConfig(newConfig: Partial<AirClickConfig>) {
    this.config = { ...this.config, ...newConfig };
  }

  public onAirClick(listener: AirClickListener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  public onStateChange(listener: AirClickStateListener): () => void {
    this.stateListeners.add(listener);
    return () => this.stateListeners.delete(listener);
  }

  public getState(): AirClickState {
    return this.state;
  }

  /**
   * Main per-frame ingestion from HandTrackingSystem.
   * Evaluates index finger kinematics and detects forward + return strokes.
   */
  public processFrame(data: HandTrackingData | null, screenWidth: number, screenHeight: number) {
    const now = Date.now();

    // 1. If hand lost or pinching: completely cancel Air Click & return to idle
    if (!data || data.isPinching || data.isFist) {
      if (this.state !== 'idle') {
        this.transition('idle', 0);
      }
      this.baselineZ = null;
      this.baselineX = null;
      this.baselineY = null;
      this.peakZDelta = 0;
      return;
    }

    const indexTip = data.fingers.index.tip;
    const indexPip = data.fingers.index.pip;
    const indexMcp = data.fingers.index.mcp;

    // Use relative depth of index tip (relative to MCP/wrist)
    // In MediaPipe, more negative z means closer to the screen/camera (forward push)
    const currentZ = indexTip.z ?? 0;
    const effectiveThreshold = (this.config.airClickDistance / Math.max(0.2, this.config.airClickSensitivity));

    // Handle Cooldown state
    if (this.state === 'cooldown') {
      const elapsedSinceClick = now - this.lastClickTime;
      if (elapsedSinceClick >= this.config.airClickCooldown) {
        // Only return to tracking if index finger has returned to neutral rest
        if (this.baselineZ !== null) {
          const forwardDisplacement = (this.baselineZ - currentZ);
          if (forwardDisplacement < effectiveThreshold * 0.4) {
            this.transition('tracking', 0);
            this.baselineZ = currentZ;
            this.baselineX = indexTip.x;
            this.baselineY = indexTip.y;
            this.peakZDelta = 0;
          }
        } else {
          this.transition('tracking', 0);
          this.baselineZ = currentZ;
          this.baselineX = indexTip.x;
          this.baselineY = indexTip.y;
        }
      }
      return;
    }

    // Initialize baseline if not set or if finger is resting
    if (this.baselineZ === null) {
      this.baselineZ = currentZ;
      this.baselineX = indexTip.x;
      this.baselineY = indexTip.y;
      this.transition('tracking', 0);
      return;
    }

    // Adapt baseline slowly when moving normally in 2D (to allow natural hand movement without false positives)
    const dx = Math.abs(indexTip.x - (this.baselineX ?? indexTip.x));
    const dy = Math.abs(indexTip.y - (this.baselineY ?? indexTip.y));
    const isMovingXY = dx > 0.05 || dy > 0.05;

    // Forward displacement: indexTip moving towards screen (negative delta in MediaPipe Z)
    const forwardDisplacement = (this.baselineZ - currentZ);

    if (this.state === 'tracking') {
      if (isMovingXY && forwardDisplacement < effectiveThreshold * 0.5) {
        // Natural cursor movement in 2D: smoothly follow baseline
        this.baselineZ = this.baselineZ * 0.85 + currentZ * 0.15;
        this.baselineX = indexTip.x;
        this.baselineY = indexTip.y;
        return;
      }

      // Detect start of forward stroke
      if (forwardDisplacement > effectiveThreshold * 0.6) {
        this.transition('pushing_forward', forwardDisplacement / effectiveThreshold);
        this.pushStartTime = now;
        this.peakZDelta = forwardDisplacement;
      } else {
        // Drift baseline gently
        this.baselineZ = this.baselineZ * 0.95 + currentZ * 0.05;
      }
    } else if (this.state === 'pushing_forward') {
      const elapsed = now - this.pushStartTime;

      // Check timeout
      if (elapsed > this.config.airClickSpeed) {
        // Too slow, reset to tracking
        this.transition('tracking', 0);
        this.baselineZ = currentZ;
        return;
      }

      if (forwardDisplacement > this.peakZDelta) {
        this.peakZDelta = forwardDisplacement;
      }

      const progress = Math.min(1.0, forwardDisplacement / effectiveThreshold);
      this.notifyProgress(progress);

      // Check if threshold reached and finger is now reversing direction (returning back)
      if (this.peakZDelta >= effectiveThreshold) {
        if (forwardDisplacement < this.peakZDelta - (effectiveThreshold * 0.28)) {
          // Reversal confirmed! Transition to returning back
          this.transition('returning', 0.85);
        }
      }
    } else if (this.state === 'returning') {
      const elapsed = now - this.pushStartTime;

      if (elapsed > this.config.airClickSpeed) {
        // Timeout, reset
        this.transition('tracking', 0);
        this.baselineZ = currentZ;
        return;
      }

      // Check if returned sufficiently towards neutral
      if (forwardDisplacement <= effectiveThreshold * 0.35) {
        // SUCCESSFUL AIR CLICK DETECTED!
        this.dispatchClick(indexTip.x * screenWidth, indexTip.y * screenHeight, elapsed);
      }
    }
  }

  private dispatchClick(screenX: number, screenY: number, durationMs: number) {
    this.lastClickTime = Date.now();
    this.transition('clicked', 1.0);

    const event: AirClickEvent = {
      screenX,
      screenY,
      depthDelta: this.peakZDelta,
      durationMs,
      timestamp: this.lastClickTime,
    };

    this.listeners.forEach((listener) => {
      try {
        listener(event);
      } catch (err) {
        console.error('Error in AirClick listener:', err);
      }
    });

    // Enter Cooldown immediately
    this.transition('cooldown', 0);
  }

  private transition(newState: AirClickState, progress: number) {
    this.state = newState;
    this.notifyProgress(progress);
  }

  private notifyProgress(progress: number) {
    this.stateListeners.forEach((listener) => {
      try {
        listener(this.state, progress);
      } catch {}
    });
  }
}

export const airClickSystem = AirClickSystem.getInstance();
