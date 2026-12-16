// Janela do Windows para https://gh3.thediaryofchris.net — sem barra de endereço, F11 = tela cheia.
const { app, BrowserWindow, Menu, dialog, shell, session } = require('electron');
const path = require('path');
const fs = require('fs');

const SITE = 'https://gh3.thediaryofchris.net/index.html';
const ORIGIN = new URL(SITE).origin;
const ALLOWED_PERMISSIONS = new Set([
  'fileSystem', 'hid', 'usb', 'serial', 'gamepad', 'fullscreen', 'media', 'audioCapture',
  'clipboard-read', 'clipboard-sanitized-write', 'pointerLock', 'window-management',
]);

// Áudio do jogo sem precisar de clique prévio.
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');
// AppImage não consegue ter o sandbox SUID do Chromium (falha em várias distros); o .deb tem.
if (process.platform === 'linux' && process.env.APPIMAGE) app.commandLine.appendSwitch('no-sandbox');

if (!app.requestSingleInstanceLock()) {
  app.quit();
}

let win = null;

function pick(title, items) {
  // Escolha simples quando há mais de um dispositivo (guitarra, controle...).
  if (items.length === 0) return null;
  if (items.length === 1) return items[0];
  const labels = items.map((i) => i.label);
  const idx = dialog.showMessageBoxSync(win, {
    type: 'question',
    title,
    message: title,
    buttons: [...labels.slice(0, 8), 'Cancelar'],
    cancelId: Math.min(labels.length, 8),
  });
  return idx >= 0 && idx < Math.min(labels.length, 8) ? items[idx] : null;
}

function setupSession(ses) {
  const ours = (url) => {
    try { return new URL(url).origin === ORIGIN; } catch { return false; }
  };
  ses.setPermissionRequestHandler((wc, permission, cb, details) => {
    cb(ours(details.requestingUrl || wc.getURL()) && ALLOWED_PERMISSIONS.has(permission));
  });
  ses.setPermissionCheckHandler((wc, permission, origin) => origin === ORIGIN && ALLOWED_PERMISSIONS.has(permission));
  ses.setDevicePermissionHandler((d) => d.origin === ORIGIN && ['hid', 'usb', 'serial'].includes(d.deviceType));

  // WebHID / WebUSB / Serial: guitarras e controles conectados direto pelo navegador.
  ses.on('select-hid-device', (event, details, callback) => {
    event.preventDefault();
    const chosen = pick('Escolha o dispositivo HID (guitarra/controle)', details.deviceList.map((d) => ({
      id: d.deviceId, label: `${d.name || 'Dispositivo'} (${d.vendorId.toString(16)}:${d.productId.toString(16)})`,
    })));
    callback(chosen ? chosen.id : undefined);
  });
  ses.on('select-usb-device', (event, details, callback) => {
    event.preventDefault();
    const chosen = pick('Escolha o dispositivo USB', details.deviceList.map((d) => ({
      id: d.deviceId, label: `${d.productName || 'Dispositivo USB'} (${d.vendorId.toString(16)}:${d.productId.toString(16)})`,
    })));
    callback(chosen ? chosen.id : undefined);
  });
  ses.on('select-serial-port', (event, portList, wc, callback) => {
    event.preventDefault();
    const chosen = pick('Escolha a porta serial', portList.map((p) => ({
      id: p.portId, label: p.displayName || p.portName,
    })));
    callback(chosen ? chosen.id : '');
  });
}

let introPlaying = false;

// A intro toca só na primeira abertura de cada dia
const dayFile = () => path.join(app.getPath('userData'), 'intro-day.txt');
const todayStr = () => { const d = new Date(); return d.getFullYear() + '-' + (d.getMonth() + 1) + '-' + d.getDate(); };
const seenToday = () => { try { return fs.readFileSync(dayFile(), 'utf8') === todayStr(); } catch (e) { return false; } };
const markToday = () => { try { fs.writeFileSync(dayFile(), todayStr()); } catch (e) {} };

function createWindow() {
  win = new BrowserWindow({
    width: 1280,
    height: 720,
    backgroundColor: '#000000',
    autoHideMenuBar: true,
    title: 'Guitar Hero 3 The Legend of Rock',
    icon: path.join(__dirname, 'build', 'icon.png'),
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      backgroundThrottling: false, // não reduz o jogo quando a janela perde o foco
    },
  });
  Menu.setApplicationMenu(null);
  setupSession(win.webContents.session);

  win.webContents.on('before-input-event', (event, input) => {
    // durante a intro nenhuma tecla faz nada (só F11 e Alt+F4)
    if (introPlaying && input.type === 'keyDown' && input.key !== 'F11' && !input.alt) {
      event.preventDefault();
      return;
    }
    if (input.type === 'keyDown' && input.key === 'F11') {
      win.setFullScreen(!win.isFullScreen());
      event.preventDefault();
    }
  });

  // Links para fora do site abrem no navegador padrão.
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (new URL(url).origin !== ORIGIN) shell.openExternal(url);
    return { action: new URL(url).origin === ORIGIN ? 'allow' : 'deny' };
  });
  win.webContents.on('will-navigate', (event, url) => {
    if (new URL(url).origin !== ORIGIN) {
      event.preventDefault();
      shell.openExternal(url);
    }
  });

  // Sem internet: mostra uma página simples com botão para tentar de novo.
  win.webContents.on('did-fail-load', (_e, code, desc, url, isMainFrame) => {
    if (!isMainFrame || code === -3) return;
    win.loadURL('data:text/html;charset=utf-8,' + encodeURIComponent(`
      <body style="margin:0;background:#0b0b0f;color:#fff;font-family:sans-serif;display:flex;flex-direction:column;align-items:center;justify-content:center;height:100vh;gap:16px;text-align:center">
        <h2 style="margin:0">Não foi possível abrir o site</h2>
        <p style="margin:0;opacity:.7">Verifique sua internet e tente de novo.</p>
        <button onclick="location.href='${SITE}'" style="font-size:18px;padding:12px 28px;border-radius:12px;border:0;background:#f5a623;color:#000;font-weight:700;cursor:pointer">Tentar de novo</button>
      </body>`));
  });

  // Intro em vídeo (sem botão de pular). Quando termina, abre o jogo.
  const introDir = app.isPackaged ? path.join(process.resourcesPath, 'intro') : path.join(__dirname, 'intro');
  const introFile = path.join(introDir, 'intro.html');
  const openGame = () => { if (!introPlaying) return; introPlaying = false; markToday(); win.setTitle('Guitar Hero 3 The Legend of Rock'); win.loadURL(SITE); };
  win.webContents.on('page-title-updated', (event, title) => {
    if (title === '__INTRO_DONE__') { event.preventDefault(); openGame(); }
  });
  if (fs.existsSync(introFile) && !seenToday()) {
    introPlaying = true;
    win.loadFile(introFile);
    setTimeout(openGame, 10 * 60 * 1000); // segurança: nunca trava na intro
  } else {
    win.loadURL(SITE);
  }
  win.maximize();
  win.on('closed', () => { win = null; });
}

app.on('second-instance', () => {
  if (win) { if (win.isMinimized()) win.restore(); win.focus(); }
});
app.whenReady().then(createWindow);
app.on('window-all-closed', () => app.quit());
