import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.gabinha.ubunturm',
  appName: 'UbuntuRM',
  webDir: 'dist',
  // https://localhost: contexto seguro, exigido por getUserMedia (câmera) e pelos sensores.
  server: { androidScheme: 'https' },
  android: { backgroundColor: '#1E1A22' },
};

export default config;
