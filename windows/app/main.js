'use strict'

const { app, BrowserWindow, ipcMain, session, shell } = require('electron')
const path = require('path')
const fs = require('fs')
const crypto = require('crypto')

const APP_ID = 'com.vetra.browser'
const AD_HOSTS = [
  'doubleclick.net', 'googlesyndication.com', 'googleadservices.com',
  'google-analytics.com', 'googletagmanager.com', 'adservice.google.com',
  'ads.yahoo.com', 'advertising.com', 'adnxs.com', 'rubiconproject.com',
  'pubmatic.com', 'openx.net', 'criteo.com', 'criteo.net', 'taboola.com',
  'outbrain.com', 'scorecardresearch.com', 'quantserve.com', 'zedo.com',
  'popads.net', 'popcash.net', 'propellerads.com', 'adcash.com',
  'exoclick.com', 'juicyads.com', 'trafficjunky.net', 'adsterra.com',
  'hilltopads.net', 'clickadu.com', 'mgid.com', 'revcontent.com',
  'media.net', 'adcolony.com', 'applovin.com', 'umeng.com',
  'cnzz.com', 'hm.baidu.com', 'pos.baidu.com', 'cpro.baidu.com',
  'tanx.com', 'mmstat.com', 'alimama.com', 'gdt.qq.com',
  'e.qq.com', 'irs01.com', '51.la', 'adview.cn', 'domob.cn', 'youmi.net'
]

let win = null
let crashedRecently = 0

// ───────── 崩溃兜底：任何未捕获异常都只记录，不让进程直接消失 ─────────
function logLine(tag, err) {
  try {
    const line = new Date().toISOString() + ' [' + tag + '] ' +
      (err && err.stack ? err.stack : String(err)) + '\n'
    const f = path.join(app.getPath('userData'), 'vetra.log')
    if (fs.existsSync(f) && fs.statSync(f).size > 256 * 1024) fs.unlinkSync(f)
    fs.appendFileSync(f, line)
  } catch (e) { /* 日志失败也不能拖垮程序 */ }
}

process.on('uncaughtException', (e) => logLine('uncaught', e))
process.on('unhandledRejection', (e) => logLine('rejection', e))

// ───────── 本地数据加密存放 ─────────
function keyFile() {
  return path.join(app.getPath('userData'), '.vk')
}
function masterKey() {
  const p = keyFile()
  try {
    const k = fs.readFileSync(p)
    if (k && k.length === 32) return k
  } catch (e) { /* 首次运行 */ }
  const k = crypto.randomBytes(32)
  try {
    fs.writeFileSync(p, k, { mode: 0o600 })
  } catch (e) {
    logLine('key', e)
  }
  return k
}
function dataFile() {
  return path.join(app.getPath('userData'), '.vd')
}
function encryptJSON(obj) {
  const iv = crypto.randomBytes(12)
  const ci = crypto.createCipheriv('aes-256-gcm', masterKey(), iv)
  const body = Buffer.concat([ci.update(Buffer.from(JSON.stringify(obj), 'utf8')), ci.final()])
  return Buffer.concat([iv, ci.getAuthTag(), body]).toString('base64')
}
function decryptJSON(str) {
  const buf = Buffer.from(str, 'base64')
  const iv = buf.subarray(0, 12)
  const tag = buf.subarray(12, 28)
  const body = buf.subarray(28)
  const dc = crypto.createDecipheriv('aes-256-gcm', masterKey(), iv)
  dc.setAuthTag(tag)
  return JSON.parse(Buffer.concat([dc.update(body), dc.final()]).toString('utf8'))
}
const DEFAULTS = {
  glass: 70,
  incognito: false,
  adblock: true,
  bookmarks: [],
  history: [],
  downloads: []
}
let store = Object.assign({}, DEFAULTS)
function loadStore() {
  try {
    const raw = fs.readFileSync(dataFile(), 'utf8')
    if (raw && raw.length) {
      const o = decryptJSON(raw)
      store = Object.assign({}, DEFAULTS, o || {})
    }
  } catch (e) {
    store = Object.assign({}, DEFAULTS)
  }
}
function saveStore() {
  try {
    fs.writeFileSync(dataFile(), encryptJSON(store), { mode: 0o600 })
  } catch (e) {
    logLine('save', e)
  }
}

// ───────── 广告拦截 ─────────
function hostBlocked(url) {
  try {
    if (!/^https?:/i.test(url)) return false
    let host = new URL(url).hostname.toLowerCase()
    if (host.startsWith('www.')) host = host.slice(4)
    for (const h of AD_HOSTS) {
      if (host === h || host.endsWith('.' + h)) return true
    }
  } catch (e) { /* 非法 URL 不拦 */ }
  return false
}

function setupSession() {
  try {
    session.defaultSession.webRequest.onBeforeRequest((details, cb) => {
      if (store.adblock && hostBlocked(details.url)) return cb({ cancel: true })
      cb({})
    })
  } catch (e) {
    logLine('webrequest', e)
  }

  try {
    session.defaultSession.on('will-download', (event, item) => {
      try {
        const dir = app.getPath('downloads')
        const name = item.getFilename() || ('vetra-' + Date.now())
        item.setSavePath(path.join(dir, name))
        item.once('done', (e, state) => {
          if (state === 'completed') {
            store.downloads.unshift({ url: item.getURL(), title: name, at: Date.now() })
            store.downloads = store.downloads.slice(0, 200)
            saveStore()
            if (win && !win.isDestroyed()) win.webContents.send('v:refresh')
          }
        })
      } catch (err) {
        logLine('download', err)
      }
    })
  } catch (e) {
    logLine('dlhook', e)
  }
}

// ───────── 窗口 ─────────
function createWindow() {
  win = new BrowserWindow({
    width: 1120,
    height: 780,
    minWidth: 460,
    minHeight: 520,
    backgroundColor: '#08080A',
    title: 'Vetra',
    icon: path.join(__dirname, 'icon.ico'),
    autoHideMenuBar: true,
    show: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      webviewTag: true,
      sandbox: false,
      spellcheck: false,
      devTools: false,
      backgroundThrottling: false
    }
  })

  win.removeMenu()
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'))
  win.once('ready-to-show', () => win.show())

  // 界面进程崩了自动拉回来
  win.webContents.on('render-process-gone', (e, details) => {
    logLine('render-gone', JSON.stringify(details))
    crashedRecently++
    if (crashedRecently <= 5 && win && !win.isDestroyed()) {
      setTimeout(() => {
        try {
          win.reload()
        } catch (err) {
          logLine('reload', err)
        }
      }, 300)
    }
  })

  win.webContents.on('unresponsive', () => logLine('unresponsive', 'ui'))
  win.webContents.on('responsive', () => { crashedRecently = 0 })
  win.on('closed', () => { win = null })
}

app.on('child-process-gone', (e, details) => logLine('child-gone', JSON.stringify(details)))

// 只允许单开
const gotLock = app.requestSingleInstanceLock()
if (!gotLock) {
  app.quit()
} else {
  app.on('second-instance', () => {
    if (win) {
      if (win.isMinimized()) win.restore()
      win.focus()
    }
  })
}

// webview 里的新窗口一律在当前窗口打开
app.on('web-contents-created', (event, contents) => {
  try {
    contents.setWindowOpenHandler(({ url }) => {
      if (/^https?:/i.test(url)) {
        if (contents.getType() === 'webview') contents.loadURL(url)
        else if (win) win.webContents.send('v:open', url)
      }
      return { action: 'deny' }
    })
    contents.on('will-navigate', (e, url) => {
      if (!/^(https?|about|file|data|blob):/i.test(url)) e.preventDefault()
    })
    if (contents.getType() === 'webview') {
      contents.on('render-process-gone', () => {
        try {
          contents.reload()
        } catch (err) {
          logLine('wv-gone', err)
        }
      })
    }
  } catch (e) {
    logLine('wc', e)
  }
})

// ───────── IPC ─────────
ipcMain.handle('v:get', () => store)

ipcMain.handle('v:set', (e, patch) => {
  try {
    if (patch && typeof patch === 'object') {
      store = Object.assign({}, store, patch)
      if (Array.isArray(store.bookmarks)) store.bookmarks = store.bookmarks.slice(0, 300)
      if (Array.isArray(store.history)) store.history = store.history.slice(0, 500)
      saveStore()
    }
  } catch (err) {
    logLine('set', err)
  }
  return store
})

// 抓当前窗口画面，用来做玻璃底图
ipcMain.handle('v:capture', async () => {
  try {
    if (!win || win.isDestroyed()) return null
    const img = await win.webContents.capturePage()
    if (!img || img.isEmpty()) return null
    return img.toDataURL()
  } catch (e) {
    logLine('capture', e)
    return null
  }
})

ipcMain.handle('v:external', (e, url) => {
  try {
    if (/^https?:/i.test(url)) shell.openExternal(url)
  } catch (err) { /* 打不开就算了 */ }
})

// ───────── 启动 ─────────
app.whenReady().then(() => {
  try {
    app.setAppUserModelId(APP_ID)
  } catch (e) { /* 老版本没有这个接口 */ }
  loadStore()
  setupSession()
  createWindow()
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow()
  })
}).catch((e) => logLine('ready', e))

app.on('window-all-closed', () => {
  app.quit()
})
