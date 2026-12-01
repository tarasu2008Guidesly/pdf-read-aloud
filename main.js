// PDF Read Aloud — desktop shell (Electron). Loads web/index.html through a private app:// scheme
// so the bundled PDF engine (ES modules) loads offline on Windows, macOS and Linux.
const { app, BrowserWindow, protocol, net, ipcMain, Menu, dialog, shell } = require("electron");
const path = require("node:path");
const fs = require("node:fs");
const { pathToFileURL } = require("node:url");

// Linux: Chromium speaks through speech-dispatcher only when this switch is on.
if (process.platform === "linux") app.commandLine.appendSwitch("enable-speech-dispatcher");

protocol.registerSchemesAsPrivileged([
  { scheme: "app", privileges: { standard: true, secure: true, supportFetchAPI: true } },
]);

let win = null;
let pendingFile = pdfFromArgs(process.argv);

function pdfFromArgs(argv) {
  const f = argv.slice(1).find((a) => /\.pdf$/i.test(a) && fs.existsSync(a));
  return f || null;
}

function sendFile(file) {
  if (!file) return;
  if (!win) { pendingFile = file; return; }
  try {
    const bytes = fs.readFileSync(file);
    win.webContents.send("open-file", bytes, path.basename(file));
    if (win.isMinimized()) win.restore();
    win.focus();
  } catch (e) {
    dialog.showErrorBox("Could not open file", String(e.message || e));
  }
}

// One window only: a second launch (e.g. double-clicking another PDF) opens the file in the first.
if (!app.requestSingleInstanceLock()) app.quit();
app.on("second-instance", (_e, argv) => sendFile(pdfFromArgs(argv)));
// macOS: "Open With" / drag onto the Dock icon
app.on("open-file", (e, file) => { e.preventDefault(); sendFile(file); });

ipcMain.handle("initial-file", () => {
  if (!pendingFile) return null;
  const f = pendingFile; pendingFile = null;
  try { return { bytes: fs.readFileSync(f), name: path.basename(f) }; } catch { return null; }
});

async function openDialog() {
  const r = await dialog.showOpenDialog(win, { properties: ["openFile"], filters: [{ name: "PDF", extensions: ["pdf"] }] });
  if (!r.canceled && r.filePaths[0]) sendFile(r.filePaths[0]);
}

function createWindow() {
  win = new BrowserWindow({
    width: 1280, height: 860, minWidth: 380, minHeight: 500,
    title: "PDF Read Aloud",
    icon: path.join(__dirname, "build", "icon.png"),
    webPreferences: { preload: path.join(__dirname, "preload.js"), contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  win.loadURL("app://local/index.html");
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:/.test(url)) shell.openExternal(url); return { action: "deny" }; });
  win.on("closed", () => { win = null; });
}

app.whenReady().then(() => {
  const root = path.join(__dirname, "web");
  protocol.handle("app", (req) => {
    const rel = decodeURIComponent(new URL(req.url).pathname);
    const file = path.normalize(path.join(root, rel));
    if (!file.startsWith(root)) return new Response("Not found", { status: 404 });
    return net.fetch(pathToFileURL(file).toString());
  });

  const isMac = process.platform === "darwin";
  Menu.setApplicationMenu(Menu.buildFromTemplate([
    ...(isMac ? [{ role: "appMenu" }] : []),
    { label: "File", submenu: [
      { label: "Open PDF…", accelerator: "CmdOrCtrl+O", click: openDialog },
      { type: "separator" }, isMac ? { role: "close" } : { role: "quit" } ] },
    { role: "editMenu" },
    { label: "View", submenu: [{ role: "reload" }, { role: "toggleDevTools" }, { type: "separator" }, { role: "togglefullscreen" }] },
  ]));

  createWindow();
  app.on("activate", () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});

app.on("window-all-closed", () => { if (process.platform !== "darwin") app.quit(); });
