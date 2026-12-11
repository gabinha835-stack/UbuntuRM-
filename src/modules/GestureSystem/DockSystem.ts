export class DockSystem {
  private static instance: DockSystem;

  private constructor() {}

  public static getInstance(): DockSystem {
    if (!DockSystem.instance) {
      DockSystem.instance = new DockSystem();
    }
    return DockSystem.instance;
  }

  /**
   * Clamps Dock coordinates safely within screen bounds
   */
  public clampDockPosition(
    targetX: number,
    targetY: number,
    screenWidth: number,
    screenHeight: number
  ): { x: number; y: number } {
    const minX = 4;
    const maxX = Math.max(4, screenWidth - 65);
    const minY = 35;
    const maxY = Math.max(35, screenHeight - 120);

    return {
      x: Math.max(minX, Math.min(maxX, targetX)),
      y: Math.max(minY, Math.min(maxY, targetY)),
    };
  }

  /**
   * Checks if screen point is over Dock body or drag handles
   */
  public isOverDock(screenX: number, screenY: number): boolean {
    const dockEl = document.getElementById('ubunturm-sidebar-dock');
    if (!dockEl) return false;
    const r = dockEl.getBoundingClientRect();
    const margin = 16;
    return (
      screenX >= r.left - margin &&
      screenX <= r.right + margin &&
      screenY >= r.top - margin &&
      screenY <= r.bottom + margin
    );
  }
}

export const dockSystem = DockSystem.getInstance();
