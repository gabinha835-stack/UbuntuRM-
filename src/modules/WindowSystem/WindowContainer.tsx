import React, { useState, useEffect } from 'react';
import { WindowState, WindowId, SystemSettings } from '../../types';
import { VirtualWindow } from './VirtualWindow';
import { HomeContent } from './content/HomeContent';
import { AppsContent } from './content/AppsContent';
import { GamesContent } from './content/GamesContent';
import { FilesContent } from './content/FilesContent';
import { WindowsManagerContent } from './content/WindowsManagerContent';
import { SettingsContent } from './content/SettingsContent';
import { TerminalContent } from './content/TerminalContent';
import { gyroscopeSystem, SpatialOffset, DevicePose, SpatialProjection } from '../Sensors/GyroscopeSystem';
import { Pin } from 'lucide-react';
import * as LucideIcons from 'lucide-react';

interface WindowContainerProps {
  windows: WindowState[];
  onFocusWindow: (id: string) => void;
  onCloseWindow: (id: string) => void;
  onMinimizeWindow: (id: string) => void;
  onMaximizeToggle: (id: string) => void;
  onMoveWindow: (id: string, x: number, y: number) => void;
  onDragEndWindow?: (id: string) => void;
  onToggleAnchorWindow?: (id: string) => void;
  onOpenWindow: (id: WindowId) => void;
  onCascadeWindows: () => void;
  settings: SystemSettings;
  onUpdateSettings: (newSettings: Partial<SystemSettings>) => void;
  onToggleCameraFacing: () => void;
  pinchGrabbedWindowId?: string | null;
  pinchHoveredBtnId?: string | null;
  eye?: 'left' | 'right' | 'mono';
}

export const WindowContainer: React.FC<WindowContainerProps> = ({
  windows,
  onFocusWindow,
  onCloseWindow,
  onMinimizeWindow,
  onMaximizeToggle,
  onMoveWindow,
  onDragEndWindow,
  onToggleAnchorWindow,
  onOpenWindow,
  onCascadeWindows,
  settings,
  onUpdateSettings,
  onToggleCameraFacing,
  pinchGrabbedWindowId = null,
  pinchHoveredBtnId = null,
  eye = 'mono',
}) => {
  const [gyroOffset, setGyroOffset] = useState<SpatialOffset>(() => gyroscopeSystem.getCurrentOffset());
  const [devicePose, setDevicePose] = useState<DevicePose>(() => gyroscopeSystem.getCurrentPose());

  useEffect(() => {
    gyroscopeSystem.setEnabled(settings.gyroscopeEnabled);
    gyroscopeSystem.setSensitivity(settings.gyroscopeSensitivity);

    const unsubscribe = gyroscopeSystem.subscribe((offset, pose) => {
      setGyroOffset(offset);
      setDevicePose(pose);
    });

    return () => unsubscribe();
  }, [settings.gyroscopeEnabled, settings.gyroscopeSensitivity]);

  const renderWindowContent = (win: WindowState) => {
    switch (win.id) {
      case 'home':
        return (
          <HomeContent
            onOpenWindow={onOpenWindow}
            onToggleCameraFacing={onToggleCameraFacing}
            cameraFacing={settings.cameraFacing}
          />
        );
      case 'apps':
        return <AppsContent onOpenWindow={onOpenWindow} />;
      case 'games':
        return <GamesContent />;
      case 'files':
        return <FilesContent />;
      case 'windows':
        return (
          <WindowsManagerContent
            windows={windows}
            onFocusWindow={onFocusWindow}
            onToggleMinimize={onMinimizeWindow}
            onCloseWindow={onCloseWindow}
            onCascadeWindows={onCascadeWindows}
          />
        );
      case 'settings':
        return (
          <SettingsContent
            settings={settings}
            onUpdateSettings={onUpdateSettings}
            onToggleCameraFacing={onToggleCameraFacing}
          />
        );
      case 'terminal':
        return <TerminalContent />;
      default:
        return (
          <div className="p-6 text-white text-xs">
            Janela {win.title} pronta para exibição holográfica.
          </div>
        );
    }
  };

  // Compute spatial projections for each window
  const projections: Record<string, SpatialProjection> = {};
  windows.forEach((win) => {
    projections[win.id] = gyroscopeSystem.calculateSpatialProjection(
      win.worldAnchor,
      win.position,
      pinchGrabbedWindowId === win.id
    );
  });

  return (
    <div
      id={eye === 'mono' || eye === 'left' ? 'window-system-layer' : `window-system-layer-${eye}`}
      className={`${eye === 'mono' ? 'fixed' : 'absolute'} inset-0 pointer-events-none z-10 overflow-hidden`}
    >
      {/* Windows List */}
      {windows.map((win) => {
        const proj = projections[win.id];
        return (
          <VirtualWindow
            key={win.id}
            windowState={win}
            onFocus={onFocusWindow}
            onClose={onCloseWindow}
            onMinimize={onMinimizeWindow}
            onMaximizeToggle={onMaximizeToggle}
            onMove={onMoveWindow}
            onDragEnd={onDragEndWindow}
            onToggleAnchor={onToggleAnchorWindow}
            uiOpacity={settings.uiOpacity}
            glassBlur={settings.glassBlur}
            gyroOffset={gyroOffset}
            spatialProjection={proj}
            isPinchGrabbed={pinchGrabbedWindowId === win.id}
            pinchHoveredBtnId={pinchHoveredBtnId}
            eye={eye}
          >
            {renderWindowContent(win)}
          </VirtualWindow>
        );
      })}

      {/* Spatial Radar Indicators for offscreen anchored windows */}
      <div className="fixed inset-0 pointer-events-none z-20">
        {windows
          .filter(
            (w) =>
              w.isOpen &&
              !w.isMinimized &&
              !w.isMaximized &&
              (w.worldAnchor ? w.worldAnchor.isAnchored : true) &&
              projections[w.id]?.isOffscreen &&
              pinchGrabbedWindowId !== w.id
          )
          .map((w) => {
            const proj = projections[w.id];
            const IconComp = (LucideIcons as any)[w.iconName] || LucideIcons.AppWindow;

            return (
              <div
                key={`radar-${w.id}`}
                onClick={() => {
                  onFocusWindow(w.id);
                  gyroscopeSystem.recenter();
                }}
                title={`${w.title} fixada nesta parede (Clique para recentralizar)`}
                className={`fixed flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-[#1c1622]/90 border border-cyan-400/50 text-cyan-200 text-xs font-mono backdrop-blur-md shadow-2xl cursor-pointer hover:scale-105 pointer-events-auto transition-transform ${
                  proj.offscreenDirection === 'left'
                    ? 'left-3 top-1/3 -translate-y-1/2'
                    : proj.offscreenDirection === 'right'
                    ? 'right-3 top-1/3 -translate-y-1/2'
                    : proj.offscreenDirection === 'up'
                    ? 'top-12 left-1/3 -translate-x-1/2'
                    : 'bottom-6 left-1/3 -translate-x-1/2'
                }`}
              >
                <Pin className="w-3.5 h-3.5 fill-cyan-400 text-cyan-300 animate-pulse" />
                <IconComp className="w-3.5 h-3.5 text-[#E95420]" />
                <span className="font-semibold text-[11px] truncate max-w-[120px]">{w.title}</span>
                <span className="text-[10px] text-cyan-400 opacity-80">
                  {Math.round(proj.distanceDegrees)}°
                </span>
              </div>
            );
          })}
      </div>
    </div>
  );
};
