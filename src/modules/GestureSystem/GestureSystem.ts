import { GestureEvent, GestureType, HandTrackingData, WindowState } from '../../types';
import { handTrackingSystem } from '../HandTrackingSystem/HandTrackingSystem';
import { airClickSystem, AirClickConfig, AirClickEvent } from './AirClickSystem';
import { pinchMoveSystem, PinchMoveConfig, PinchDragState } from './PinchMoveSystem';
import { cursorSystem, CursorState } from './CursorSystem';
import { scrollSystem } from './ScrollSystem';
import { dockSystem } from './DockSystem';
import { windowSystemGestures } from './WindowSystemGestures';

export interface UnifiedGestureConfig {
  airClickDistance: number;
  airClickSpeed: number;
  airClickCooldown: number;
  airClickSensitivity: number;
  pinchMoveSensitivity: number;
  pinchMoveSmoothing: number;
}

export interface GestureCoordinatorCallbacks {
  onAirClick?: (event: AirClickEvent, targetEl: HTMLElement | null) => void;
  onPinchMoveWindow?: (windowId: string, x: number, y: number) => void;
  onPinchMoveDock?: (x: number, y: number) => void;
  onPinchScroll?: (direction: 'up' | 'down') => void;
  onPinchStateChange?: (isPinching: boolean, type: string | null) => void;
}

/**
 * GestureSystem
 * 
 * High-level Gesture Orchestrator for UbuntuRM.
 * Coordinates AirClickSystem, PinchMoveSystem, CursorSystem, ScrollSystem, and DockSystem.
 * 
 * Strict boundary rules:
 * - ☝️ (Index pointing): controls cursor, highlights hovered elements without auto-clicking.
 * - ☝️ (Forward -> Back): Air Click on the highlighted button/control.
 * - 🤏 (Pinch + Drag): exclusively for moving Dock, moving Windows, or scrolling Pages.
 * - Pinch NEVER clicks buttons.
 * - Air Click NEVER drags or moves interfaces.
 * - Mutually exclusive states prevent any accidental cross-gestures.
 */
export class GestureSystem {
  private static instance: GestureSystem;
  private unsubscribeHand: (() => void) | null = null;
  private activeWindowsGetter: () => WindowState[] = () => [];
  private callbacks: GestureCoordinatorCallbacks = {};
  private currentGesture: GestureType = 'none';

  private constructor() {
    this.initPipeline();
  }

  public static getInstance(): GestureSystem {
    if (!GestureSystem.instance) {
      GestureSystem.instance = new GestureSystem();
    }
    return GestureSystem.instance;
  }

  public setWindowsProvider(provider: () => WindowState[]) {
    this.activeWindowsGetter = provider;
  }

  public setCallbacks(callbacks: GestureCoordinatorCallbacks) {
    this.callbacks = { ...this.callbacks, ...callbacks };
  }

  public updateConfig(config: Partial<UnifiedGestureConfig>) {
    airClickSystem.updateConfig({
      airClickDistance: config.airClickDistance,
      airClickSpeed: config.airClickSpeed,
      airClickCooldown: config.airClickCooldown,
      airClickSensitivity: config.airClickSensitivity,
    });

    pinchMoveSystem.updateConfig({
      pinchMoveSensitivity: config.pinchMoveSensitivity,
      pinchMoveSmoothing: config.pinchMoveSmoothing,
    });
  }

  private initPipeline() {
    // Connect AirClick detection with CursorSystem visual feedback & click execution
    airClickSystem.onAirClick((event) => {
      const clickedEl = cursorSystem.triggerAirClickAction(event.screenX, event.screenY);
      this.callbacks.onAirClick?.(event, clickedEl);
    });

    // Start consuming HandTracking frames
    this.unsubscribeHand = handTrackingSystem.subscribe((data) => {
      this.processFrame(data);
    });
  }

  private processFrame(data: HandTrackingData | null) {
    const screenW = typeof window !== 'undefined' ? window.innerWidth : 1000;
    const screenH = typeof window !== 'undefined' ? window.innerHeight : 600;

    // 1. PINCH DRAG INTERACTION (Strictly for moving: Dock, Windows, and Scrolling Pages)
    if (data && data.isPinching) {
      this.currentGesture = 'pinch_move';

      pinchMoveSystem.processPinch(data, screenW, screenH, (rawX, rawY) => {
        const windows = this.activeWindowsGetter();

        // Priority A: Pinch over Dock
        if (dockSystem.isOverDock(rawX, rawY)) {
          const dockEl = document.getElementById('ubunturm-sidebar-dock');
          const rect = dockEl?.getBoundingClientRect();
          return {
            type: 'dock',
            id: 'dock',
            initialPos: rect ? { x: rect.left, y: rect.top } : undefined,
          };
        }

        // Priority B: Pinch over Window Titlebar or Body -> Move Window!
        const winTitlebar = windowSystemGestures.findWindowTitlebar(rawX, rawY, windows);
        if (winTitlebar) {
          return {
            type: 'window',
            id: winTitlebar.id,
            initialPos: winTitlebar.position,
          };
        }

        const winUnderPoint = windowSystemGestures.findWindowUnderPoint(rawX, rawY, windows);
        if (winUnderPoint) {
          // Check if there is a scrollable container under the pinch point
          const hitEl = document.elementFromPoint(rawX, rawY);
          const scrollable = scrollSystem.findScrollableContainer(hitEl);

          if (scrollable) {
            // Target is a scrollable page!
            return {
              type: 'scroll',
              id: winUnderPoint.id,
              element: scrollable,
            };
          }

          // Otherwise, moving the window itself
          return {
            type: 'window',
            id: winUnderPoint.id,
            initialPos: winUnderPoint.position,
          };
        }

        return { type: null, id: null };
      });

      const dragState = pinchMoveSystem.getDragState();
      if (dragState.isActive) {
        if (dragState.targetType === 'dock') {
          const offset = pinchMoveSystem.getTargetOffset();
          const targetPos = dockSystem.clampDockPosition(
            dragState.currentSmoothedPos.x - offset.x,
            dragState.currentSmoothedPos.y - offset.y,
            screenW,
            screenH
          );
          this.callbacks.onPinchMoveDock?.(targetPos.x, targetPos.y);
        } else if (dragState.targetType === 'window' && dragState.targetId) {
          const offset = pinchMoveSystem.getTargetOffset();
          const minX = 10;
          const maxX = Math.max(10, screenW - 100);
          const minY = 35;
          const maxY = Math.max(35, screenH - 80);

          const targetX = Math.max(minX, Math.min(maxX, dragState.currentSmoothedPos.x - offset.x));
          const targetY = Math.max(minY, Math.min(maxY, dragState.currentSmoothedPos.y - offset.y));

          this.callbacks.onPinchMoveWindow?.(dragState.targetId, targetX, targetY);
        } else if (dragState.targetType === 'scroll') {
          const dir = dragState.scrollDirection;
          if (dir !== 'idle') {
            this.callbacks.onPinchScroll?.(dir);
          }
        }
      }

      this.callbacks.onPinchStateChange?.(dragState.isActive, dragState.targetType);

      // Inhibit Cursor & AirClick when pinching
      cursorSystem.updatePointer(null, screenW, screenH);
      airClickSystem.processFrame(null, screenW, screenH);
      return;
    }

    // Pinch is NOT active
    if (pinchMoveSystem.getDragState().isActive) {
      pinchMoveSystem.endPinch();
      this.callbacks.onPinchStateChange?.(false, null);
    }

    // 2. INDEX FINGER CURSOR & AIR CLICK
    if (data) {
      this.currentGesture = 'point_hover';

      // Update virtual pointer position and detect hovered buttons
      cursorSystem.updatePointer(data, screenW, screenH);

      // Process Air Click kinematic detector (Forward -> Back stroke)
      airClickSystem.processFrame(data, screenW, screenH);
    } else {
      this.currentGesture = 'none';
      cursorSystem.updatePointer(null, screenW, screenH);
      airClickSystem.processFrame(null, screenW, screenH);
      this.callbacks.onPinchStateChange?.(false, null);
    }
  }

  public getCurrentGesture(): GestureType {
    return this.currentGesture;
  }
}

export const gestureSystem = GestureSystem.getInstance();
