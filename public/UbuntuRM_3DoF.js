/**
 * UbuntuRM_3DoF.js
 * 
 * Camada de compatibilidade para o sistema 3DoF do UbuntuRM.
 * IMPORTANTE: Para evitar múltiplos listeners disputando o DeviceOrientationEvent,
 * este arquivo não anexa listeners autônomos. Toda a captura é centralizada
 * no motor unificado UbuntuRM3DoF da aplicação.
 */

(function (root, factory) {
  if (typeof define === 'function' && define.amd) {
    define([], factory);
  } else if (typeof module === 'object' && module.exports) {
    module.exports = factory();
  } else {
    if (!root.UbuntuRM3DoF) {
      root.UbuntuRM3DoF = factory();
    }
  }
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  class UbuntuRM3DoFCompat {
    constructor() {
      // Não registra listeners automáticos no carregamento
    }

    get instance() {
      if (typeof window !== 'undefined' && window.ubuntuRM3DoF) {
        return window.ubuntuRM3DoF;
      }
      return null;
    }

    getState() {
      if (typeof window !== 'undefined' && window.ubuntuRM3DoF) {
        return window.ubuntuRM3DoF.getState();
      }
      return {
        enabled: false,
        isListening: false,
        isReceiving: false,
        isAvailable: false,
        isCalibrated: false,
        permissionState: 'prompt',
        yaw: 0,
        pitch: 0,
        roll: 0,
        rawAlpha: 0,
        rawBeta: 0,
        rawGamma: 0,
        baseAlpha: 0,
        baseBeta: 0,
        baseGamma: 0,
        smoothing: 0.22,
        lastUpdated: 0,
      };
    }

    activate() {
      if (typeof window !== 'undefined' && window.ubuntuRM3DoF) {
        return window.ubuntuRM3DoF.activate();
      }
      return Promise.resolve({ success: false, message: 'UbuntuRM3DoF não inicializado' });
    }

    recenter() {
      if (typeof window !== 'undefined' && window.ubuntuRM3DoF) {
        window.ubuntuRM3DoF.recenter();
      }
    }
  }

  return UbuntuRM3DoFCompat;
});
