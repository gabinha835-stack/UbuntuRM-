import { Point3D, HandTrackingData } from '../../types';

export interface CursorState {
  screenX: number;
  screenY: number;
  normX: number;
  normY: number;
  isVisible: boolean;
  isHoveringButton: boolean;
  hoveredElement: HTMLElement | null;
  hoveredButtonId: string | null;
  hoveredLabel: string | null;
  isPressedAnimation: boolean;
  airClickProgress: number;
}

type CursorListener = (state: CursorState) => void;

/**
 * CursorSystem
 * 
 * Controls the virtual pointer via the index finger tip.
 * - Tracks smooth screen coordinates.
 * - Detects interactive UI elements underneath the cursor.
 * - Provides subtle visual highlight without auto-clicking.
 * - Triggers quick physical press animation on Air Click.
 */
export class CursorSystem {
  private static instance: CursorSystem;

  private state: CursorState = {
    screenX: 0,
    screenY: 0,
    normX: 0.5,
    normY: 0.5,
    isVisible: false,
    isHoveringButton: false,
    hoveredElement: null,
    hoveredButtonId: null,
    hoveredLabel: null,
    isPressedAnimation: false,
    airClickProgress: 0,
  };

  private listeners: Set<CursorListener> = new Set();
  private prevElement: HTMLElement | null = null;
  private pressTimeoutId: any = null;

  private constructor() {}

  public static getInstance(): CursorSystem {
    if (!CursorSystem.instance) {
      CursorSystem.instance = new CursorSystem();
    }
    return CursorSystem.instance;
  }

  public subscribe(listener: CursorListener): () => void {
    this.listeners.add(listener);
    listener(this.state);
    return () => this.listeners.delete(listener);
  }

  public getState(): CursorState {
    return this.state;
  }

  /**
   * Updates pointer position and performs element detection
   */
  public updatePointer(
    data: HandTrackingData | null,
    screenWidth: number,
    screenHeight: number,
    airClickProgress = 0
  ) {
    if (!data) {
      if (this.state.isVisible) {
        this.clearHover();
        this.state = {
          ...this.state,
          isVisible: false,
          isHoveringButton: false,
          hoveredElement: null,
          hoveredButtonId: null,
          hoveredLabel: null,
        };
        this.notify();
      }
      return;
    }

    const indexTip = data.fingers.index.tip;
    const rawX = indexTip.x * screenWidth;
    const rawY = indexTip.y * screenHeight;

    // Smooth cursor coordinates with light exponential moving average (fast and responsive)
    const smoothX = this.state.isVisible ? this.state.screenX * 0.3 + rawX * 0.7 : rawX;
    const smoothY = this.state.isVisible ? this.state.screenY * 0.3 + rawY * 0.7 : rawY;

    // Element detection underneath the cursor
    let hoveredEl: HTMLElement | null = null;
    let label: string | null = null;

    if (typeof document !== 'undefined') {
      const rawHit = document.elementFromPoint(smoothX, smoothY);
      if (rawHit) {
        // Look for buttons, links, controls, tabs, or dock icons
        const interactive = rawHit.closest(
          'button, a, input, select, textarea, [role="button"], [role="tab"], [tabindex="0"], label, .interactive-click'
        ) as HTMLElement | null;

        if (interactive) {
          hoveredEl = interactive;
          label = this.extractLabel(interactive);
        }
      }
    }

    // Manage hover CSS class on target element
    if (hoveredEl !== this.prevElement) {
      if (this.prevElement) {
        this.prevElement.classList.remove('ubunturm-air-hover');
      }
      if (hoveredEl) {
        hoveredEl.classList.add('ubunturm-air-hover');
      }
      this.prevElement = hoveredEl;
    }

    this.state = {
      screenX: smoothX,
      screenY: smoothY,
      normX: smoothX / screenWidth,
      normY: smoothY / screenHeight,
      isVisible: true,
      isHoveringButton: hoveredEl !== null,
      hoveredElement: hoveredEl,
      hoveredButtonId: hoveredEl?.id || null,
      hoveredLabel: label,
      isPressedAnimation: this.state.isPressedAnimation,
      airClickProgress,
    };

    this.notify();
  }

  /**
   * Executes the visual press animation and dispatches DOM click
   */
  public triggerAirClickAction(x: number, y: number): HTMLElement | null {
    const el = this.state.hoveredElement || (typeof document !== 'undefined' ? (document.elementFromPoint(x, y) as HTMLElement) : null);

    // Trigger visual press effect on cursor
    this.state.isPressedAnimation = true;
    this.notify();

    if (this.pressTimeoutId) clearTimeout(this.pressTimeoutId);
    this.pressTimeoutId = setTimeout(() => {
      this.state.isPressedAnimation = false;
      this.notify();
    }, 180);

    if (el) {
      // Small element push animation
      el.classList.add('ubunturm-air-pressed');
      setTimeout(() => {
        el.classList.remove('ubunturm-air-pressed');
      }, 160);

      const targetInteractive = (el.closest(
        'button, a, input, select, textarea, [role="button"], [role="tab"], [tabindex="0"], label'
      ) as HTMLElement) || el;

      // Dispatch real DOM click events
      targetInteractive.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, clientX: x, clientY: y }));
      targetInteractive.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, clientX: x, clientY: y }));
      targetInteractive.click();

      return targetInteractive;
    }

    return null;
  }

  private clearHover() {
    if (this.prevElement) {
      this.prevElement.classList.remove('ubunturm-air-hover');
      this.prevElement = null;
    }
  }

  private extractLabel(el: HTMLElement): string {
    const aria = el.getAttribute('aria-label') || el.getAttribute('title');
    if (aria) return aria.trim().slice(0, 22);
    if (el instanceof HTMLInputElement) {
      return el.placeholder ? el.placeholder.slice(0, 20) : 'Digitar';
    }
    const text = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
    if (text) return text.slice(0, 20);
    return 'Botão';
  }

  private notify() {
    this.listeners.forEach((listener) => {
      try {
        listener(this.state);
      } catch (err) {
        console.error('Error in CursorSystem listener:', err);
      }
    });
  }
}

export const cursorSystem = CursorSystem.getInstance();
