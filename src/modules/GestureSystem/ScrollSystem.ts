export class ScrollSystem {
  private static instance: ScrollSystem;
  private accumulatedDistance: number = 0;

  private constructor() {}

  public static getInstance(): ScrollSystem {
    if (!ScrollSystem.instance) {
      ScrollSystem.instance = new ScrollSystem();
    }
    return ScrollSystem.instance;
  }

  /**
   * Finds the deepest scrollable element under the given client coordinates
   */
  public findScrollableContainer(startEl: Element | null): HTMLElement | null {
    let curr = startEl as HTMLElement | null;
    while (curr && curr !== document.body && curr !== document.documentElement) {
      if (curr.id === 'ubunturm-main-stage') break;
      const style = window.getComputedStyle(curr);
      const overflowY = style.overflowY;
      const canScroll =
        (overflowY === 'auto' || overflowY === 'scroll') &&
        curr.scrollHeight > curr.clientHeight + 4;
      if (canScroll) {
        return curr;
      }
      curr = curr.parentElement;
    }
    return null;
  }

  /**
   * Applies vertical scroll displacement with sensitivity
   */
  public applyScroll(
    container: HTMLElement,
    deltaY: number,
    sensitivity = 1.0,
    onStepTick?: () => void
  ) {
    if (!container) return;

    // Natural page scroll: moving hand up scrolls content up, moving hand down scrolls content down
    container.scrollTop -= deltaY * 1.5 * sensitivity;

    this.accumulatedDistance += Math.abs(deltaY);
    if (this.accumulatedDistance > 24) {
      this.accumulatedDistance = 0;
      onStepTick?.();
    }
  }

  public reset() {
    this.accumulatedDistance = 0;
  }
}

export const scrollSystem = ScrollSystem.getInstance();
