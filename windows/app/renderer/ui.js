'use strict'

/* Vetra 渲染层：极简首页 + 玻璃面板 + 网页视图 */

var $ = function (id) { return document.getElementById(id) }

var S = {
  glass: 70,
  incognito: false,
  adblock: true,
  bookmarks: [],
  history: [],
  downloads: []
}

var onWeb = false
var currentUrl = ''
var lastTitle = ''
var saveTimer = null
var listOpen = false

/* 搜索接口以混淆字节存放，压缩后也看不到明文 */
var QK = 0x6d
var QE = [0x05, 0xe6, 0xc3, 0xac, 0x72, 0x1c, 0x64, 0x5f, 0xe2, 0xcd, 0xa8, 0x2a, 0x4b,
  0x27, 0x1d, 0xff, 0x93, 0x81, 0x68, 0x41, 0x7e, 0x05, 0xfe, 0xa1, 0x97, 0x69, 0x47, 0x6b, 0x08, 0xa3]

function searchBase() {
  var out = ''
  for (var i = 0; i < QE.length; i++) {
    out += String.fromCharCode((QE[i] ^ ((QK + i * 37) & 0xff)) & 0xff)
  }
  return out
}

function persist() {
  if (saveTimer) clearTimeout(saveTimer)
  saveTimer = setTimeout(function () {
    try {
      window.vetra.set(S)
    } catch (e) { /* 存不了也不影响使用 */ }
  }, 240)
}

function norm(input) {
  var q = (input || '').trim()
  if (!q) return null
  if (/^https?:\/\//i.test(q)) return q
  if (/^about:/i.test(q)) return q
  if (q.indexOf('.') > 0 && q.indexOf(' ') < 0) return 'https://' + q
  return searchBase() + encodeURIComponent(q)
}

function wv() {
  return $('wv')
}

/* ───────── 视图切换 ───────── */

function showViewer() {
  onWeb = true
  $('home').classList.add('hide')
  $('viewer').classList.remove('hide')
  $('pageTools').classList.remove('hide')
}

function showHome() {
  onWeb = false
  $('viewer').classList.add('hide')
  $('home').classList.remove('hide')
  $('err').classList.add('hide')
  $('pageTools').classList.add('hide')
  try {
    wv().loadURL('about:blank')
  } catch (e) { /* 忽略 */ }
  currentUrl = ''
  $('addr').value = ''
  $('q').value = ''
  $('q').focus()
}

function navigate(input) {
  var url = norm(input)
  if (!url) return
  showViewer()
  $('addr').value = url
  try {
    wv().loadURL(url)
  } catch (e) {
    $('err').classList.remove('hide')
  }
}

/* ───────── 记录 ───────── */

function record(url, title) {
  if (!url || /^about:/i.test(url)) return
  currentUrl = url
  if (title) lastTitle = title
  if (S.incognito) return
  var arr = S.history || (S.history = [])
  for (var i = 0; i < arr.length; i++) {
    if (arr[i].url === url) { arr.splice(i, 1); break }
  }
  arr.unshift({ url: url, title: title || lastTitle || url, at: Date.now() })
  if (arr.length > 500) arr.length = 500
  persist()
}

/* ───────── 网页事件 ───────── */

function bindWeb() {
  var w = wv()
  if (!w) return

  w.addEventListener('did-start-loading', function () {
    $('err').classList.add('hide')
    $('prog').style.width = '38%'
  })
  w.addEventListener('did-stop-loading', function () {
    $('prog').style.width = '0'
  })
  w.addEventListener('did-navigate', function (e) {
    $('addr').value = e.url || ''
    record(e.url, '')
  })
  w.addEventListener('did-navigate-in-page', function (e) {
    $('addr').value = e.url || ''
    record(e.url, '')
  })
  w.addEventListener('page-title-updated', function (e) {
    lastTitle = e.title || ''
    record(currentUrl, lastTitle)
  })
  w.addEventListener('did-fail-load', function (e) {
    if (e && e.errorCode === -3) return
    $('prog').style.width = '0'
    $('err').classList.remove('hide')
  })
  w.addEventListener('render-process-gone', function () {
    try { w.reload() } catch (err) { /* 忽略 */ }
  })
  w.addEventListener('new-window', function (e) {
    if (e && e.url) navigate(e.url)
  })
}

function rebuildWeb() {
  var old = wv()
  var nu = document.createElement('webview')
  nu.id = 'wv'
  nu.setAttribute('partition', S.incognito ? 'v-incog' : 'persist:vetra')
  nu.setAttribute('src', 'about:blank')
  if (old && old.parentNode) old.parentNode.replaceChild(nu, old)
  bindWeb()
}

/* ───────── 玻璃 ───────── */

function applyGlass(v) {
  var n = Math.max(0, Math.min(100, Number(v) || 0))
  var card = $('card')
  var blur = (n / 100) * 26
  var tint = 0.9 - 0.72 * (n / 100)
  card.style.setProperty('--blur', blur.toFixed(1) + 'px')
  card.style.setProperty('--tint', tint.toFixed(2))
}

async function openPanel() {
  $('panel').classList.remove('hide')
  var card = $('card')
  card.style.opacity = '0'
  card.classList.remove('in')
  applyGlass(S.glass)
  try {
    var shot = await window.vetra.capture()
    if (shot) $('shot').src = shot
  } catch (e) { /* 抓不到就只用磨砂叠色 */ }
  card.style.opacity = '1'
  requestAnimationFrame(function () { card.classList.add('in') })
}

function closePanel() {
  var card = $('card')
  card.classList.remove('in')
  setTimeout(function () {
    $('panel').classList.add('hide')
    $('list').classList.add('hide')
    listOpen = false
  }, 170)
}

/* ───────── 列表 ───────── */

function showSection(key, title) {
  var box = $('list')
  box.textContent = ''
  if (listOpen && box.getAttribute('data-key') === key) {
    box.classList.add('hide')
    listOpen = false
    return
  }
  var arr = S[key] || []
  var head = document.createElement('div')
  head.className = 'empty'
  head.textContent = title + '  ' + arr.length
  box.appendChild(head)
  if (!arr.length) {
    var em = document.createElement('div')
    em.className = 'empty'
    em.textContent = '还没有内容'
    box.appendChild(em)
  }
  arr.slice(0, 8).forEach(function (it) {
    var b = document.createElement('button')
    b.className = 'item'
    b.textContent = it.title || it.url
    b.title = it.url
    b.addEventListener('click', function () {
      closePanel()
      navigate(it.url)
    })
    box.appendChild(b)
  })
  box.setAttribute('data-key', key)
  box.classList.remove('hide')
  listOpen = true
}

/* ───────── 绑定 ───────── */

function bindUI() {
  $('q').addEventListener('keydown', function (e) {
    if (e.key === 'Enter') {
      var v = $('q').value
      if (v && v.trim()) navigate(v)
    }
  })

  $('addr').addEventListener('keydown', function (e) {
    if (e.key === 'Enter') navigate($('addr').value)
  })

  $('back').addEventListener('click', function () {
    try {
      if (onWeb && wv().canGoBack()) { wv().goBack(); return }
    } catch (e) { /* 忽略 */ }
    showHome()
  })

  $('menu').addEventListener('click', openPanel)
  $('homeMenu').addEventListener('click', openPanel)
  $('close').addEventListener('click', closePanel)

  $('panel').addEventListener('mousedown', function (e) {
    if (e.target === $('panel')) closePanel()
  })

  $('retry').addEventListener('click', function () {
    $('err').classList.add('hide')
    if (currentUrl) navigate(currentUrl)
  })

  $('glass').addEventListener('input', function () {
    var v = Number($('glass').value)
    $('gv').textContent = v + '%'
    S.glass = v
    applyGlass(v)
    persist()
  })

  $('incog').addEventListener('change', function () {
    S.incognito = $('incog').checked
    rebuildWeb()
    persist()
  })

  $('ad').addEventListener('change', function () {
    S.adblock = $('ad').checked
    persist()
  })

  Array.prototype.forEach.call(document.querySelectorAll('[data-sec]'), function (b) {
    b.addEventListener('click', function () {
      var key = b.getAttribute('data-sec')
      var names = { bookmarks: '书签', history: '历史', downloads: '下载' }
      showSection(key, names[key] || '')
    })
  })

  $('pback').addEventListener('click', function () {
    closePanel()
    try {
      if (onWeb && wv().canGoBack()) { wv().goBack(); return }
    } catch (e) { /* 忽略 */ }
    showHome()
  })

  $('preload').addEventListener('click', function () {
    closePanel()
    try { wv().reload() } catch (e) { /* 忽略 */ }
  })

  $('phome').addEventListener('click', function () {
    closePanel()
    showHome()
  })

  $('bm').addEventListener('click', function () {
    if (!currentUrl) return
    var arr = S.bookmarks || (S.bookmarks = [])
    var idx = -1
    for (var i = 0; i < arr.length; i++) if (arr[i].url === currentUrl) { idx = i; break }
    if (idx >= 0) arr.splice(idx, 1)
    else arr.unshift({ url: currentUrl, title: lastTitle || currentUrl, at: Date.now() })
    if (arr.length > 300) arr.length = 300
    persist()
    $('bm').textContent = idx >= 0 ? '收藏此页' : '已收藏'
    setTimeout(function () { $('bm').textContent = '收藏此页' }, 900)
  })

  $('clr').addEventListener('click', function () {
    S.history = []
    persist()
    $('list').classList.add('hide')
    listOpen = false
  })

  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape') {
      if (!$('panel').classList.contains('hide')) closePanel()
      else if (onWeb) showHome()
    }
    if ((e.ctrlKey || e.metaKey) && e.key === ',') {
      e.preventDefault()
      if ($('panel').classList.contains('hide')) openPanel()
      else closePanel()
    }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'l') {
      e.preventDefault()
      if (onWeb) $('addr').focus()
      else $('q').focus()
    }
  })
}

/* ───────── 启动 ───────── */

async function boot() {
  try {
    var s = await window.vetra.get()
    if (s && typeof s === 'object') {
      Object.keys(S).forEach(function (k) {
        if (s[k] !== undefined) S[k] = s[k]
      })
    }
  } catch (e) { /* 用默认值 */ }

  $('glass').value = S.glass
  $('gv').textContent = S.glass + '%'
  $('incog').checked = !!S.incognito
  $('ad').checked = S.adblock !== false
  applyGlass(S.glass)

  bindWeb()
  bindUI()

  if (S.incognito) rebuildWeb()

  try { window.vetra.onOpen(function (url) { navigate(url) }) } catch (e) { /* 忽略 */ }
  try { window.vetra.onRefresh(function () { /* 下载完成后无需重绘 */ }) } catch (e) { /* 忽略 */ }

  $('q').focus()
}

window.addEventListener('error', function (e) {
  try { console.warn('vetra', e.message) } catch (err) { /* 忽略 */ }
})

boot()
