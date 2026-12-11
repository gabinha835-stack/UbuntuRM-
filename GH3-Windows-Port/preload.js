const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("gh3", {
  startGame: () => ipcRenderer.send("gh3-start-game")
});