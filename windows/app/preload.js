'use strict'

const { contextBridge, ipcRenderer } = require('electron')

contextBridge.exposeInMainWorld('vetra', {
  get: () => ipcRenderer.invoke('v:get'),
  set: (patch) => ipcRenderer.invoke('v:set', patch),
  capture: () => ipcRenderer.invoke('v:capture'),
  external: (url) => ipcRenderer.invoke('v:external', url),
  onOpen: (cb) => ipcRenderer.on('v:open', (e, url) => cb(url)),
  onRefresh: (cb) => ipcRenderer.on('v:refresh', () => cb())
})
