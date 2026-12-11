import { HandTrackingData, WindowState } from '../../types';

export type PinchMoveTargetType = 'window' | 'dock' | 'scroll' | null;

export interface PinchMoveConfig {
  pinchMoveSensitivity: number; // Multiplier (0.5 - 2.0)
  pinchMoveSmoothing: number;   // Exponential smoothing factor (0.1 - 0.95, default 0.35)
}

export interface PinchDragState {
  isActive: boolean;
  targetType: PinchMoveTargetType;
  targetId: string | null;
  startPos: { x: number; y: number };
  currentSmoothedPos: { x: number; y: number };
  deltaX: number;
  deltaY: number;
  scrollDirection: 'up' | 'down' | 'idle';
}

type PinchMoveListener = (state: PinchDragState) => void;

/**
 * PinchMoveSystem
 * 
 * Handles spatial drag-and-move interactions via PINCH:
 * - Moving the Dock
 * - Moving virtual windows
 * - Scrolling / moving pages up and down
 * 
 * Includes stabilization filters (EMA smoothing + deadband threshold)
 * to eliminate natural hand-tracking tremors and jitters.
 * 
 * Strictly separated from clicking (pinching NEVER clicks buttons).
 */
export class PinchMoveSystem {
  private static instance: PinchMoveSystem;

  private config: PinchMoveConfig = {
    pinchMoveSensitivity: 1.0,
    pinchMoveSmoothing: 0.35,
  };

  private isPinching: boolean = false;
  private targetType: PinchMoveTargetType = null;
  private targetId: string | null = null;
  private startScreenPos: { x: number; y: number } = { x: 0, y: 0 };
  private smoothedPos: { x: number; y: number } = { x: 0, y: 0 };
  private lastRawPos: { x: number; y: number } = { x: 0, y: 0 };
  private targetOffset: { x: number; y: number } = { x: 0, y: 0 };
  private scrollTargetEl: HTMLElement | null = null;
  private accumulatedScroll: number = 0;
  private lostGraceFrames: number = 0;

  private listeners: Set<PinchMoveListener> = new Set();

  private constructor() {}

  public static getInstance(): PinchMoveSystem {
    if (!PinchMoveSystem.instance) {
      PinchMoveSystem.instance = new PinchMoveSystem();
    }
    return PinchMoveSystem.instance;
  }

  public updateConfig(newConfig: Partial<PinchMoveConfig>) {
    this.config = { ...this.config, ...newConfig };
  }

  public subscribe(listener: PinchMoveListener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  public getDragState(): PinchDragState {
    return {
      isActive: this.isPinching && this.targetType !== null,
      targetType: this.targetType,
      targetId: this.targetId,
      startPos: this.startScreenPos,
      currentSmoothedPos: this.smoothedPos,
      deltaX: this.smoothedPos.x - this.startScreenPos.x,
      deltaY: this.smoothedPos.y - this.startScreenPos.y,
      scrollDirection: this.getScrollDirection(),
    };
  }

  public getScrollDirection(): 'up' | 'down' | 'idle' {
    const dy = this.smoothedPos.y - this.lastRawPos.y;
    if (Math.abs(dy) < 1.5) return 'idle';
    return dy < 0 ? 'up' : 'down';
  }

  /**
   * Evaluates pinch state and stabilizes movement coordinates
   */
  public processPinch(
    data: HandTrackingData | null,
    screenWidth: number,
    screenHeight: number,
    findTarget: (x: number, y: number) => {
      type: PinchMoveTargetType;
      id: string | null;
      element?: HTMLElement | null;
      initialPos?: { x: number; y: number };
    }
  ) {
    if (!data) {
      if (this.isPinching) {
        this.lostGraceFrames++;
        if (this.lostGraceFrames > 5) {
          this.endPinch();
        }
      }
      return;
    }

    this.lostGraceFrames = 0;

    // Center of pinch in screen coordinates
    const rawX = (data.pinchCenter?.x ?? ((data.fingers.thumb.tip.x + data.fingers.index.tip.x) * 0.5)) * screenWidth;
    const rawY = (data.pinchCenter?.y ?? ((data.fingers.thumb.tip.y + data.fingers.index.tip.y) * 0.5)) * screenHeight;

    // Hysteresis on pinch distance for rock-solid grab stability
    const isPinchActive = this.isPinching
      ? data.pinchDistance < 0.12 || data.isPinching
      : data.isPinching || data.pinchDistance < 0.08;

    if (isPinchActive) {
      if (!this.isPinching) {
        // START PINCH GESTURE
        this.isPinching = true;
        this.startScreenPos = { x: rawX, y: rawY };
        this.smoothedPos = { x: rawX, y: rawY };
        this.lastRawPos = { x: rawX, y: rawY };

        // Determine what element is under the pinch point (Window, Dock, or Scrollable Page)
        const target = findTarget(rawX, rawY);
        this.targetType = target.type;
        this.targetId = target.id;
        this.scrollTargetEl = target.element ?? null;

        if (target.initialPos) {
          this.targetOffset = {
            x: rawX - target.initialPos.x,
            y: rawY - target.initialPos.y,
          };
        } else {
          this.targetOffset = { x: 0, y: 0 };
        }
      } else {
        // CONTINUOUS PINCH MOVEMENT (Apply EMA Smoothing & Tremor Filter)
        const alpha = Math.max(0.05, Math.min(0.9, 1.0 - this.config.pinchMoveSmoothing));
        
        // Deadband filter: ignore micro movements < 1.0px to eliminate camera landmark noise
        const diffX = (rawX - this.smoothedPos.x) * this.config.pinchMoveSensitivity;
        const diffY = (rawY - this.smoothedPos.y) * this.config.pinchMoveSensitivity;

        const effectiveDiffX = Math.abs(diffX) > 0.8 ? diffX : 0;
        const effectiveDiffY = Math.abs(diffY) > 0.8 ? diffY : 0;

        this.lastRawPos = { ...this.smoothedPos };
        this.smoothedPos = {
          x: this.smoothedPos.x + effectiveDiffX * alpha,
          y: this.smoothedPos.y + effectiveDiffY * alpha,
        };

        // If scrolling, apply scroll delta to target element
        if (this.targetType === 'scroll' && this.scrollTargetEl) {
          const dy = this.smoothedPos.y - this.lastRawPos.y;
          // Natural page drag: dragging hand down moves content down, dragging up moves content up
          this.scrollTargetEl.scrollTop -= dy * 1.5;
        }
      }

      this.notifyListeners();
    } else {
      if (this.isPinching) {
        this.endPinch();
      }
    }
  }

  public endPinch() {
    this.isPinching = false;
    this.targetType = null;
    this.targetId = null;
    this.scrollTargetEl = null;
    this.lostGraceFrames = 0;
    this.notifyListeners();
  }

  public getTargetOffset(): { x: number; y: number } {
    return this.targetOffset;
  }

  private notifyListeners() {
    const state = this.getDragState();
    this.listeners.forEach((listener) => {
      try {
        listener(state);
      } catch (err) {
        console.error('Error in PinchMove listener:', err);
      }
    });
  }
}

export const pinchMoveSystem = PinchMoveSystem.getInstance();
