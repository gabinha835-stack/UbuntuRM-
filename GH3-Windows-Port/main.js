const { app, BrowserWindow, ipcMain, shell } = require("electron");
const path = require("node:path");

const GAME_URL = "https://gh3.thediaryofchris.net/index.html";
let mainWindow;

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1280,
    height: 720,
    minWidth: 900,
    minHeight: 540,
    backgroundColor: "#000000",
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  });

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith("https://")) shell.openExternal(url);
    return { action: "deny" };
  });

  mainWindow.webContents.on("will-navigate", (event, url) => {
    if (url.startsWith("file://")) return;
    if (url.startsWith("https://gh3.thediaryofchris.net/")) return;
    event.preventDefault();
    if (url.startsWith("https://")) shell.openExternal(url);
  });

  mainWindow.loadFile(path.join(__dirname, "intro.html"));
}

ipcMain.on("gh3-start-game", () => {
  if (mainWindow && !mainWindow.isDestroyed()) mainWindow.loadURL(GAME_URL);
});

app.whenReady().then(() => {
  app.commandLine.appendSwitch("autoplay-policy", "no-user-gesture-required");
  createWindow();
  app.on("activate", () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});