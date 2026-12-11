import type { CapacitorConfig } from '@capacitor/cli';

const SITE = 'https://gh3.thediaryofchris.net';

const config: CapacitorConfig = {
  appId: 'com.gabinha.gh3web',
  appName: 'GH3 Web',
  webDir: 'www',
  server: {
    // O app abre o site direto, em tela cheia, sem barra de endereço.
    url: `${SITE}/index.html`,
    androidScheme: 'https',
    allowNavigation: ['gh3.thediaryofchris.net', '*.thediaryofchris.net'],
    // Página mostrada se o site não carregar (sem internet).
    errorPath: 'error.html',
  },
  android: { backgroundColor: '#000000' },
};

export default config;
