// Safe bridge between the desktop shell and the page: only PDF bytes pass through.
const { contextBridge, ipcRenderer } = require("electron");
contextBridge.exposeInMainWorld("desktop", {
  initialFile: () => ipcRenderer.invoke("initial-file"),
  onOpenFile: (cb) => ipcRenderer.on("open-file", (_e, bytes, name) => cb(bytes, name)),
});
