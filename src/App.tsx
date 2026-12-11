/**
 * UbuntuRM - Ubuntu Realidade Mista
 * "Realidade mista com a liberdade do Linux."
 */

import React, { useState, useEffect, useCallback, useRef, useMemo } from 'react';
import { WindowState, WindowId, SystemSettings, MenuCategory, WorldAnchor } from './types';
import { CameraSystem } from './modules/CameraSystem/CameraSystem';
import { SidebarDock } from './modules/UI/SidebarDock';
import { TopStatusBar } from './modules/UI/TopStatusBar';
import { OrientationNotice } from './modules/UI/OrientationNotice';
import { WindowContainer } from './modules/WindowSystem/WindowContainer';
import { MainMenuOverlay } from './modules/MenuSystem/MainMenuOverlay';
import { HandTrackingHUD } from './modules/HandTrackingSystem/HandTrackingHUD';
import { handTrackingSystem } from './modules/HandTrackingSystem/HandTrackingSystem';
import { gestureSystem } from './modules/GestureSystem/GestureSystem';
import { cursorSystem } from './modules/GestureSystem/CursorSystem';
import { soundEffects } from './modules/AudioSystem/soundEffects';
import { gyroscopeSystem, SpatialProjection } from './modules/Sensors/GyroscopeSystem';
import { DiagnosticPanel3DoF } from './modules/UI/DiagnosticPanel3DoF';

export default function App() {
  const [showDiagnostic, setShowDiagnostic] = useState<boolean>(true);
  // System Settings state
  const [settings, setSettings] = useState<SystemSettings>({
    cameraFacing: 'environment', // Rear real-world camera preferred for MR
    uiOpacity: 0.75,
    glassBlur: true,
    accentColor: 'ubuntu_orange',
    showHandTrackingHUD: true,
    showCameraStats: false,
    hapticFeedback: true,
    soundEffects: true,
    gyroscopeEnabled: true,
    gyroscopeSensitivity: 1.0,
    splitScreenVR: false,
    splitScreenMode: 'halves',
    fisheyeEnabled: false,
    fisheyeIntensity: 0.5,
    cardboardProfile: null,
    airClickDistance: 0.038,
    airClickSpeed: 420,
    airClickCooldown: 320,
    airClickSensitivity: 1.0,
    pinchMoveSensitivity: 1.0,
    pinchMoveSmoothing: 0.35,
  });

  // Dock position state (freely movable and persisted)
  const [dockPosition, setDockPosition] = useState<{ x: number; y: number }>(() => {
    if (typeof window !== 'undefined') {
      try {
        const saved = localStorage.getItem('ubunturm_dock_pos');
        if (saved) {
          const parsed = JSON.parse(saved);
          if (typeof parsed.x === 'number' && typeof parsed.y === 'number') {
            return parsed;
          }
        }
      } catch {
        // ignore
      }
    }
    return { x: 8, y: typeof window !== 'undefined' ? Math.max(40, window.innerHeight / 2 - 180) : 100 };
  });

  const handleMoveDock = useCallback((newPos: { x: number; y: number }) => {
    setDockPosition(newPos);
    try {
      localStorage.setItem('ubunturm_dock_pos', JSON.stringify(newPos));
    } catch {
      // ignore
    }
  }, []);

  const dockPositionRef = useRef(dockPosition);
  useEffect(() => {
    dockPositionRef.current = dockPosition;
  }, [dockPosition]);

  // Spatial Wall Anchoring State for Dock (6DoF World-Locked: painel fica parado no espaço real)
  const [isDockAnchored, setIsDockAnchored] = useState<boolean>(() => {
    if (typeof window !== 'undefined') {
      try {
        const saved = localStorage.getItem('ubunturm_dock_anchored');
        if (saved !== null) {
          return saved === 'true';
        }
      } catch {
        // ignore
      }
    }
    // Padrão: ATIVO (6DoF / 3DoF parado no espaço físico)
    return true;
  });
  const [dockAnchor, setDockAnchor] = useState<WorldAnchor>(() =>
    gyroscopeSystem.createAnchor(dockPosition.x, dockPosition.y, true, '6dof')
  );
  const dockAnchorRef = useRef<WorldAnchor>(dockAnchor);
  useEffect(() => {
    dockAnchorRef.current = dockAnchor;
  }, [dockAnchor]);

  const [dockProjection, setDockProjection] = useState<SpatialProjection>(() =>
    gyroscopeSystem.calculateSpatialProjection(dockAnchor, dockPosition, false)
  );

  // Main Menu Overlay state
  const [isMainMenuOpen, setIsMainMenuOpen] = useState<boolean>(false);

  // Highest z-index tracking
  const [topZIndex, setTopZIndex] = useState<number>(20);

  // Windows State Manager
  const [windows, setWindows] = useState<WindowState[]>([
    {
      id: 'home',
      title: 'UbuntuRM - Central de Realidade Mista',
      iconName: 'Home',
      isOpen: false,
      isMinimized: false,
      isMaximized: false,
      position: { x: 90, y: 55 },
      size: { width: 500, height: 420 },
      zIndex: 10,
    },
    {
      id: 'apps',
      title: 'Aplicativos MR',
      iconName: 'Smartphone',
      isOpen: false,
      isMinimized: false,
      isMaximized: false,
      position: { x: 140, y: 75 },
      size: { width: 520, height: 420 },
      zIndex: 10,
    },
    {
      id: 'windows',
      title: 'Gerenciador de Janelas',
      iconName: 'AppWindow',
      isOpen: false,
      isMinimized: false,
      isMaximized: false,
      position: { x: 180, y: 90 },
      size: { width: 460, height: 380 },
      zIndex: 10,
    },
    {
      id: 'files',
      title: 'Arquivos Nautilus MR',
      iconName: 'Folder',
      isOpen: false,
      isMinimized: false,
      isMaximized: false,
      position: { x: 210, y: 100 },
      size: { width: 520, height: 390 },
      zIndex: 10,
    },
    {
      id: 'games',
      title: 'Jogos Espaciais MR',
      iconName: 'Gamepad2',
      isOpen: false,
      isMinimized: false,
      isMaximized: false,
      position: { x: 160, y: 80 },
      size: { width: 490, height: 400 },
      zIndex: 10,
    },
    {
      id: 'settings',
      title: 'Configurações do UbuntuRM',
      iconName: 'Settings',
      isOpen: false,
      isMinimized: false,
      isMaximized: false,
      position: { x: 190, y: 85 },
      size: { width: 480, height: 420 },
      zIndex: 10,
    },
    {
      id: 'terminal',
      title: 'Terminal Bash MR',
      iconName: 'Terminal',
      isOpen: false,
      isMinimized: false,
      isMaximized: false,
      position: { x: 230, y: 110 },
      size: { width: 520, height: 380 },
      zIndex: 10,
    },
  ]);

  // Bring window to front
  const focusWindow = useCallback((id: string) => {
    setTopZIndex((prevZ) => {
      const nextZ = prevZ + 1;
      setWindows((prevWindows) =>
        prevWindows.map((w) => (w.id === id ? { ...w, zIndex: nextZ, isMinimized: false } : w))
      );
      return nextZ;
    });
  }, []);

  // Spatial Wall Anchoring Handlers
  const handleToggleDockAnchor = useCallback(() => {
    setIsDockAnchored((prev) => {
      const next = !prev;
      const newAnchor = gyroscopeSystem.createAnchor(dockPositionRef.current.x, dockPositionRef.current.y, next, '6dof');
      setDockAnchor(newAnchor);
      dockAnchorRef.current = newAnchor;
      try {
        localStorage.setItem('ubunturm_dock_anchored', String(next));
      } catch {
        // ignore
      }
      if (next && settings.soundEffects) {
        soundEffects.playAnchorLock();
      }
      return next;
    });
  }, [settings.soundEffects]);

  const handleRecenterDock = useCallback(() => {
    const newAnchor = gyroscopeSystem.createAnchor(dockPositionRef.current.x, dockPositionRef.current.y, true, '6dof');
    setDockAnchor(newAnchor);
    dockAnchorRef.current = newAnchor;
    setIsDockAnchored(true);
    setDockProjection(gyroscopeSystem.calculateSpatialProjection(newAnchor, dockPositionRef.current, false));
    if (settings.soundEffects) {
      soundEffects.playAnchorLock();
    }
  }, [settings.soundEffects]);

  const handleDockDragEnd = useCallback(() => {
    if (isDockAnchored) {
      const newAnchor = gyroscopeSystem.createAnchor(dockPositionRef.current.x, dockPositionRef.current.y, true, '6dof');
      setDockAnchor(newAnchor);
      dockAnchorRef.current = newAnchor;
      if (settings.soundEffects) {
        soundEffects.playAnchorLock();
      }
    }
  }, [isDockAnchored, settings.soundEffects]);

  const handleToggleWindowAnchor = useCallback((id: string) => {
    setWindows((prev) =>
      prev.map((w) => {
        if (w.id === id) {
          const currentlyAnchored = w.worldAnchor ? w.worldAnchor.isAnchored : true;
          const next = !currentlyAnchored;
          const newAnchor = gyroscopeSystem.createAnchor(w.position.x, w.position.y, next, '6dof');
          if (next && settings.soundEffects) {
            soundEffects.playAnchorLock();
          }
          return {
            ...w,
            worldAnchor: newAnchor,
          };
        }
        return w;
      })
    );
  }, [settings.soundEffects]);

  const handleWindowDragEnd = useCallback((id: string) => {
    setWindows((prev) =>
      prev.map((w) => {
        if (w.id === id) {
          const isAnchored = w.worldAnchor ? w.worldAnchor.isAnchored : true;
          const newAnchor = gyroscopeSystem.createAnchor(w.position.x, w.position.y, isAnchored, '6dof');
          return {
            ...w,
            worldAnchor: newAnchor,
          };
        }
        return w;
      })
    );
    if (settings.soundEffects) {
      soundEffects.playAnchorLock();
    }
  }, [settings.soundEffects]);

  // Open / Toggle Window
  const openWindow = useCallback(
    (id: WindowId) => {
      setTopZIndex((prevZ) => {
        const nextZ = prevZ + 1;
        setWindows((prevWindows) =>
          prevWindows.map((w) => {
            if (w.id === id) {
              const anchor = w.worldAnchor || gyroscopeSystem.createAnchor(w.position.x, w.position.y, true);
              return {
                ...w,
                isOpen: true,
                isMinimized: false,
                zIndex: nextZ,
                worldAnchor: anchor,
              };
            }
            return w;
          })
        );
        return nextZ;
      });
    },
    []
  );

  // Close Window
  const closeWindow = useCallback((id: string) => {
    setWindows((prev) => prev.map((w) => (w.id === id ? { ...w, isOpen: false } : w)));
  }, []);

  // Minimize Window
  const minimizeWindow = useCallback((id: string) => {
    setWindows((prev) =>
      prev.map((w) => (w.id === id ? { ...w, isMinimized: !w.isMinimized } : w))
    );
  }, []);

  // Maximize / Restore Toggle
  const maximizeToggle = useCallback((id: string) => {
    setWindows((prev) =>
      prev.map((w) => {
        if (w.id === id) {
          return { ...w, isMaximized: !w.isMaximized };
        }
        return w;
      })
    );
  }, []);

  // Move Window Position
  const moveWindow = useCallback((id: string, x: number, y: number) => {
    setWindows((prev) =>
      prev.map((w) => (w.id === id ? { ...w, position: { x, y } } : w))
    );
  }, []);

  // Cascade open windows for tidy arrangement
  const cascadeWindows = useCallback(() => {
    let offset = 0;
    setWindows((prev) =>
      prev.map((w) => {
        if (!w.isOpen) return w;
        const newPos = { x: 85 + offset * 35, y: 55 + offset * 30 };
        offset++;
        const isAnchored = w.worldAnchor ? w.worldAnchor.isAnchored : true;
        return {
          ...w,
          isMinimized: false,
          isMaximized: false,
          position: newPos,
          worldAnchor: gyroscopeSystem.createAnchor(newPos.x, newPos.y, isAnchored),
        };
      })
    );
  }, []);

  // Update System Settings
  const updateSettings = useCallback((newSettings: Partial<SystemSettings>) => {
    setSettings((prev) => ({ ...prev, ...newSettings }));
  }, []);

  // Toggle Camera facing (rear / front)
  const toggleCameraFacing = useCallback(() => {
    setSettings((prev) => ({
      ...prev,
      cameraFacing: prev.cameraFacing === 'environment' ? 'user' : 'environment',
    }));
  }, []);

  // Handle Menu Category Selection
  const handleSelectCategory = useCallback(
    (cat: MenuCategory) => {
      const mapping: Record<MenuCategory, WindowId> = {
        HOME: 'home',
        APPS: 'apps',
        GAMES: 'games',
        FILES: 'files',
        WINDOWS: 'windows',
        SETTINGS: 'settings',
      };
      openWindow(mapping[cat]);
    },
    [openWindow]
  );

  // Gestures & Interaction state
  const [pinchGrabbedWindowId, setPinchGrabbedWindowId] = useState<string | null>(null);
  const [isPinchMovingDock, setIsPinchMovingDock] = useState<boolean>(false);
  const [isPinchScrolling, setIsPinchScrolling] = useState<boolean>(false);
  const [scrollDirection, setScrollDirection] = useState<'up' | 'down' | 'idle'>('idle');
  const [hoveredButtonId, setHoveredButtonId] = useState<string | null>(null);

  // Subscribe to CursorSystem for interactive hover highlights
  useEffect(() => {
    const unsub = cursorSystem.subscribe((state) => {
      setHoveredButtonId(state.hoveredButtonId);
    });
    return () => unsub();
  }, []);

  // Recalculate 6DoF spatial projection for Dock in real time (60fps) as user moves head or device
  useEffect(() => {
    const unsub = gyroscopeSystem.subscribe((_offset, _pose) => {
      if (isDockAnchored) {
        setDockProjection(
          gyroscopeSystem.calculateSpatialProjection(
            dockAnchorRef.current,
            dockPositionRef.current,
            isPinchMovingDock
          )
        );
      }
    });
    return () => unsub();
  }, [isDockAnchored, isPinchMovingDock]);

  // Keep windows in ref for tracking callbacks
  const windowsRef = useRef(windows);
  useEffect(() => {
    windowsRef.current = windows;
  }, [windows]);

  // Connect Gesture System configuration & callbacks
  useEffect(() => {
    gestureSystem.setWindowsProvider(() => windowsRef.current);
  }, []);

  useEffect(() => {
    gestureSystem.updateConfig({
      airClickDistance: settings.airClickDistance,
      airClickSpeed: settings.airClickSpeed,
      airClickCooldown: settings.airClickCooldown,
      airClickSensitivity: settings.airClickSensitivity,
      pinchMoveSensitivity: settings.pinchMoveSensitivity,
      pinchMoveSmoothing: settings.pinchMoveSmoothing,
    });
  }, [
    settings.airClickDistance,
    settings.airClickSpeed,
    settings.airClickCooldown,
    settings.airClickSensitivity,
    settings.pinchMoveSensitivity,
    settings.pinchMoveSmoothing,
  ]);

  useEffect(() => {
    gestureSystem.setCallbacks({
      onAirClick: (event, clickedEl) => {
        if (settings.soundEffects) {
          soundEffects.playAirClick();
        }
        if (settings.hapticFeedback && typeof navigator !== 'undefined' && navigator.vibrate) {
          navigator.vibrate([20, 30, 20]);
        }

        if (clickedEl) {
          // Check window controls
          if (clickedEl.id.startsWith('btn-close-')) {
            const winId = clickedEl.id.replace('btn-close-', '');
            closeWindow(winId);
          } else if (clickedEl.id.startsWith('btn-minimize-')) {
            const winId = clickedEl.id.replace('btn-minimize-', '');
            minimizeWindow(winId);
          } else if (clickedEl.id.startsWith('btn-maximize-')) {
            const winId = clickedEl.id.replace('btn-maximize-', '');
            maximizeToggle(winId);
          } else if (clickedEl.id.startsWith('btn-anchor-')) {
            const winId = clickedEl.id.replace('btn-anchor-', '');
            handleToggleWindowAnchor(winId);
          }
          // Check Dock buttons
          else if (clickedEl.id === 'btn-dock-anchor') {
            handleToggleDockAnchor();
          } else if (clickedEl.id === 'btn-ubunturm-launcher') {
            setIsMainMenuOpen((prev) => !prev);
          } else if (clickedEl.id.startsWith('dock-btn-')) {
            const winId = clickedEl.id.replace('dock-btn-', '') as WindowId;
            openWindow(winId);
          } else if (clickedEl.id === 'btn-dock-quick-camera') {
            toggleCameraFacing();
          }
        }
      },
      onPinchMoveWindow: (winId, x, y) => {
        focusWindow(winId);
        moveWindow(winId, x, y);
        setPinchGrabbedWindowId(winId);
      },
      onPinchMoveDock: (x, y) => {
        handleMoveDock({ x, y });
        setIsPinchMovingDock(true);
      },
      onPinchScroll: (direction) => {
        setScrollDirection(direction);
        setIsPinchScrolling(true);
        if (settings.soundEffects) {
          soundEffects.playScrollTick();
        }
        if (settings.hapticFeedback && typeof navigator !== 'undefined' && navigator.vibrate) {
          navigator.vibrate(8);
        }
      },
      onPinchStateChange: (isPinching) => {
        if (!isPinching) {
          if (pinchGrabbedWindowId) {
            handleWindowDragEnd(pinchGrabbedWindowId);
            setPinchGrabbedWindowId(null);
          }
          if (isPinchMovingDock) {
            handleDockDragEnd();
            setIsPinchMovingDock(false);
          }
          setIsPinchScrolling(false);
          setScrollDirection('idle');
          if (settings.soundEffects) {
            soundEffects.playPinchRelease();
          }
        }
      },
    });
  }, [
    closeWindow,
    minimizeWindow,
    maximizeToggle,
    handleToggleWindowAnchor,
    handleToggleDockAnchor,
    openWindow,
    toggleCameraFacing,
    focusWindow,
    moveWindow,
    handleMoveDock,
    handleWindowDragEnd,
    handleDockDragEnd,
    pinchGrabbedWindowId,
    isPinchMovingDock,
    settings.soundEffects,
    settings.hapticFeedback,
  ]);

  // Spatial pointer simulator (for testing hand tracking pinch interactions with cursor or touch)
  const handleBackgroundPointerDown = (e: React.PointerEvent) => {
    if ((e.target as HTMLElement)?.id === 'ubunturm-main-stage') {
      const normX = e.clientX / window.innerWidth;
      const normY = e.clientY / window.innerHeight;
      handTrackingSystem.updateInteractivePointer(normX, normY, true);
    }
  };

  const handleBackgroundPointerMove = (e: React.PointerEvent) => {
    if (e.buttons > 0 && handTrackingSystem.isSimulatedActive()) {
      const normX = e.clientX / window.innerWidth;
      const normY = e.clientY / window.innerHeight;
      handTrackingSystem.updateInteractivePointer(normX, normY, true);
    }
  };

  const handleBackgroundPointerUp = () => {
    handTrackingSystem.clearInteractivePointer();
  };

  const grabbedWindow = windows.find((w) => w.id === pinchGrabbedWindowId);

  return (
    <div
      id="ubunturm-main-stage"
      onPointerDown={handleBackgroundPointerDown}
      onPointerMove={handleBackgroundPointerMove}
      onPointerUp={handleBackgroundPointerUp}
      className="relative w-screen h-screen overflow-hidden bg-black text-white select-none font-sans"
    >
      {/* LAYER 0: The REAL Camera Stream (Centered background, full screen) */}
      <CameraSystem
        facingMode={settings.cameraFacing}
        onFacingModeChange={(mode) => setSettings((prev) => ({ ...prev, cameraFacing: mode }))}
        showStats={settings.showCameraStats}
        splitScreenVR={settings.splitScreenVR}
        splitScreenMode={settings.splitScreenMode}
        fisheyeEnabled={settings.fisheyeEnabled}
        fisheyeIntensity={settings.fisheyeIntensity}
      />

      {/* LAYER 1: Hand Tracking Spatial Reticles & Aura (Air Click + Pinch Move HUD) */}
      <HandTrackingHUD
        eye="mono"
        enabled={settings.showHandTrackingHUD}
        isPinchMovingWindow={!!pinchGrabbedWindowId}
        grabbedWindowName={grabbedWindow?.title}
        isPinchMovingDock={isPinchMovingDock}
        isPinchScrolling={isPinchScrolling}
        scrollDirection={scrollDirection}
      />

      {/* LAYER 2: Virtual Windows (Translucent, draggable, resizable over the camera) */}
      <WindowContainer
        eye="mono"
        windows={windows}
        onFocusWindow={focusWindow}
        onCloseWindow={closeWindow}
        onMinimizeWindow={minimizeWindow}
        onMaximizeToggle={maximizeToggle}
        onMoveWindow={moveWindow}
        onDragEndWindow={handleWindowDragEnd}
        onToggleAnchorWindow={handleToggleWindowAnchor}
        onOpenWindow={openWindow}
        onCascadeWindows={cascadeWindows}
        settings={settings}
        onUpdateSettings={updateSettings}
        onToggleCameraFacing={toggleCameraFacing}
        pinchGrabbedWindowId={pinchGrabbedWindowId}
        pinchHoveredBtnId={hoveredButtonId}
      />

      {/* LAYER 3: Ubuntu-Inspired Vertical Sidebar Dock (Movable anywhere & stays placed) */}
      <SidebarDock
        eye="mono"
        onOpenWindow={openWindow}
        onToggleMainMenu={() => setIsMainMenuOpen((prev) => !prev)}
        isMainMenuOpen={isMainMenuOpen}
        windows={windows}
        onToggleCameraFacing={toggleCameraFacing}
        cameraFacing={settings.cameraFacing}
        dockPosition={dockPosition}
        onMoveDock={handleMoveDock}
        onDockDragEnd={handleDockDragEnd}
        spatialProjection={dockProjection}
        isAnchored={isDockAnchored}
        onToggleDockAnchor={handleToggleDockAnchor}
        onRecenterDock={handleRecenterDock}
        isPinchGrabbed={isPinchMovingDock}
        pinchHoveredButtonId={hoveredButtonId}
      />

      {/* LAYER 4: Top Status Bar (Live clock, MR indicator, status icons) */}
      <TopStatusBar
        eye="mono"
        onOpenWindow={openWindow}
        onToggleMainMenu={() => setIsMainMenuOpen((prev) => !prev)}
        splitScreenVR={settings.splitScreenVR}
        onToggleSplitScreen={() => updateSettings({ splitScreenVR: !settings.splitScreenVR })}
        fisheyeEnabled={settings.fisheyeEnabled}
        onToggleFisheye={() => updateSettings({ fisheyeEnabled: !settings.fisheyeEnabled })}
        onToggleDiagnostic={() => setShowDiagnostic((prev) => !prev)}
      />

      {/* LAYER 5: UbuntuRM Main Menu Overlay (UBUNTURM, HOME, APPS, GAMES, FILES, WINDOWS, SETTINGS) */}
      <MainMenuOverlay
        eye="mono"
        isOpen={isMainMenuOpen}
        onClose={() => setIsMainMenuOpen(false)}
        onSelectCategory={handleSelectCategory}
        onOpenWindow={openWindow}
      />

      {/* LAYER 6: Non-intrusive Portrait Notice (Encourages landscape orientation for Android MR) */}
      <OrientationNotice />

      {/* LAYER 7: Diagnostic & 3DoF Sensor Telemetry Floating Panel */}
      {showDiagnostic && (
        <DiagnosticPanel3DoF isOpenDefault={true} />
      )}
    </div>
  );
}
