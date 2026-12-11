import { WindowState } from '../../types';

export interface WindowControlHit {
  type: 'close' | 'minimize' | 'maximize' | 'anchor';
  windowId: string;
  btnId: string;
}

export class WindowSystemGestures {
  private static instance: WindowSystemGestures;

  private constructor() {}

  public static getInstance(): WindowSystemGestures {
    if (!WindowSystemGestures.instance) {
      WindowSystemGestures.instance = new WindowSystemGestures();
    }
    return WindowSystemGestures.instance;
  }

  /**
   * Hit tests window controls ('X' close button, minimize, maximize)
   */
  public findWindowControl(
    screenX: number,
    screenY: number,
    windows: WindowState[]
  ): WindowControlHit | null {
    const active = windows
      .filter((w) => w.isOpen && !w.isMinimized)
      .sort((a, b) => b.zIndex - a.zIndex);

    for (const win of active) {
      const closeBtn = document.getElementById(`btn-close-${win.id}`);
      if (closeBtn) {
        const r = closeBtn.getBoundingClientRect();
        const margin = 14;
        if (
          screenX >= r.left - margin &&
          screenX <= r.right + margin &&
          screenY >= r.top - margin &&
          screenY <= r.bottom + margin
        ) {
          return { type: 'close', windowId: win.id, btnId: `btn-close-${win.id}` };
        }
      }

      const minBtn = document.getElementById(`btn-minimize-${win.id}`);
      if (minBtn) {
        const r = minBtn.getBoundingClientRect();
        const margin = 12;
        if (
          screenX >= r.left - margin &&
          screenX <= r.right + margin &&
          screenY >= r.top - margin &&
          screenY <= r.bottom + margin
        ) {
          return { type: 'minimize', windowId: win.id, btnId: `btn-minimize-${win.id}` };
        }
      }

      const maxBtn = document.getElementById(`btn-maximize-${win.id}`);
      if (maxBtn) {
        const r = maxBtn.getBoundingClientRect();
        const margin = 12;
        if (
          screenX >= r.left - margin &&
          screenX <= r.right + margin &&
          screenY >= r.top - margin &&
          screenY <= r.bottom + margin
        ) {
          return { type: 'maximize', windowId: win.id, btnId: `btn-maximize-${win.id}` };
        }
      }

      const anchorBtn = document.getElementById(`btn-anchor-${win.id}`);
      if (anchorBtn) {
        const r = anchorBtn.getBoundingClientRect();
        const margin = 12;
        if (
          screenX >= r.left - margin &&
          screenX <= r.right + margin &&
          screenY >= r.top - margin &&
          screenY <= r.bottom + margin
        ) {
          return { type: 'anchor', windowId: win.id, btnId: `btn-anchor-${win.id}` };
        }
      }
    }

    return null;
  }

  /**
   * Hit tests window titlebars for dragging
   */
  public findWindowTitlebar(
    screenX: number,
    screenY: number,
    windows: WindowState[]
  ): WindowState | null {
    const active = windows
      .filter((w) => w.isOpen && !w.isMinimized)
      .sort((a, b) => b.zIndex - a.zIndex);

    for (const win of active) {
      const tb = document.getElementById(`titlebar-${win.id}`);
      if (tb) {
        const r = tb.getBoundingClientRect();
        if (
          screenX >= r.left &&
          screenX <= r.right &&
          screenY >= r.top &&
          screenY <= r.bottom
        ) {
          return win;
        }
      }
    }
    return null;
  }

  /**
   * Hit tests window body
   */
  public findWindowUnderPoint(
    screenX: number,
    screenY: number,
    windows: WindowState[]
  ): WindowState | null {
    const active = windows
      .filter((w) => w.isOpen && !w.isMinimized)
      .sort((a, b) => b.zIndex - a.zIndex);

    for (const win of active) {
      const winEl = document.getElementById(`window-${win.id}`);
      if (winEl) {
        const r = winEl.getBoundingClientRect();
        const margin = 8;
        if (
          screenX >= r.left - margin &&
          screenX <= r.right + margin &&
          screenY >= r.top - margin &&
          screenY <= r.bottom + margin
        ) {
          return win;
        }
      }
    }
    return null;
  }
}

export const windowSystemGestures = WindowSystemGestures.getInstance();
