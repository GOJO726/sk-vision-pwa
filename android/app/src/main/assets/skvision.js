/* SK Vision app shim. Injected by the Android wrapper only.
   Adds: the app drawer (light DOM so the page's hand pointer can select it),
   voice search through the phone's own recogniser, and media keys.
   Nothing here leaves the device. */
(function () {
  if (window.SKVisionNative) return;

  var B = window.SKVisionAndroid;
  var apps = null;
  var tries = 0;
  var root, fab, sheet, grid, search, note, devLine, listening = false, pendingVoice = null;

  var CSS = [
    '#skv-root,#skv-root *{box-sizing:border-box;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,system-ui,sans-serif;-webkit-tap-highlight-color:transparent}',
    '#skv-root .skv-fab{position:fixed;right:14px;bottom:calc(16px + env(safe-area-inset-bottom,0px));width:56px;height:56px;',
    'border-radius:50%;background:rgba(16,18,26,.94);border:1px solid rgba(94,224,255,.5);color:#5ee0ff;',
    'display:flex;align-items:center;justify-content:center;z-index:2147483000;box-shadow:0 10px 28px rgba(0,0,0,.55);',
    'touch-action:manipulation;cursor:pointer;will-change:transform}',
    '#skv-root .skv-fab.flash,#skv-root .skv-app.flash,#skv-root .skv-mbtn.flash{outline:3px solid #5ee0ff;outline-offset:2px}',
    '#skv-root .skv-fab svg{width:26px;height:26px;display:block}',
    '#skv-root .skv-sheet{position:fixed;top:0;right:0;bottom:0;left:0;background:rgba(7,8,13,.985);display:none;flex-direction:column;',
    'z-index:2147483001;color:#f4f7ff}',
    '#skv-root .skv-sheet.skv-on{display:flex}',
    '#skv-root .skv-hd{display:flex;align-items:center;padding:calc(14px + env(safe-area-inset-top,0px)) 14px 8px}',
    '#skv-root .skv-hd>*+*{margin-left:10px}',
    '#skv-root .skv-hd .skv-t{flex:1;font-size:17px;font-weight:600}',
    '#skv-root .skv-hd .skv-sub{font-size:11px;color:#8d96a8;font-weight:400;display:block;margin-top:2px}',
    '#skv-root .skv-x{width:40px;height:40px;border-radius:50%;border:1px solid rgba(255,255,255,.16);background:transparent;color:#f4f7ff;font-size:20px;cursor:pointer}',
    '#skv-root .skv-searchwrap{display:flex;padding:6px 14px 10px}',
    '#skv-root .skv-searchwrap>*+*{margin-left:8px}',
    '#skv-root .skv-search{flex:1;padding:11px 14px;border-radius:14px;border:1px solid rgba(255,255,255,.14);background:rgba(255,255,255,.06);color:#f4f7ff;font-size:15px;outline:none}',
    '#skv-root .skv-mic{width:46px;border-radius:14px;border:1px solid rgba(94,224,255,.45);background:rgba(94,224,255,.1);color:#5ee0ff;font-size:18px;cursor:pointer}',
    '#skv-root .skv-mic.skv-on{background:#5ee0ff;color:#08121a}',
    '#skv-root .skv-body{flex:1;overflow-y:auto;-webkit-overflow-scrolling:touch;padding:0 10px 12px}',
    '#skv-root .skv-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(74px,1fr));grid-gap:16px 6px;gap:16px 6px;padding:6px 4px 8px}',
    '#skv-root .skv-app{display:flex;flex-direction:column;align-items:center;background:none;border:0;color:#dfe6f5;font-size:11px;text-align:center;padding:4px 2px;border-radius:16px;cursor:pointer;touch-action:manipulation}',
    '#skv-root .skv-app:active{background:rgba(94,224,255,.12)}',
    '#skv-root .skv-app>*+*{margin-top:7px}',
    '#skv-root .skv-app img{width:46px;height:46px;border-radius:12px;background:rgba(255,255,255,.07);display:block}',
    '#skv-root .skv-app .skv-ph{width:46px;height:46px;border-radius:12px;background:rgba(255,255,255,.1);display:flex;align-items:center;justify-content:center;font-size:18px;font-weight:600;color:#9fb3c8}',
    '#skv-root .skv-app span{max-width:76px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}',
    '#skv-root .skv-note{padding:10px 6px 0;color:#8d96a8;font-size:11.5px;line-height:1.5}',
    '#skv-root .skv-media{display:flex;justify-content:center;padding:10px 14px 0}',
    '#skv-root .skv-media>*+*{margin-left:10px}',
    '#skv-root .skv-mbtn{width:54px;height:44px;border-radius:14px;border:1px solid rgba(255,255,255,.14);background:rgba(255,255,255,.05);color:#dfe6f5;font-size:16px;cursor:pointer}',
    '#skv-root .skv-foot{display:flex;padding:10px 14px calc(14px + env(safe-area-inset-bottom,0px));border-top:1px solid rgba(255,255,255,.08)}',
    '#skv-root .skv-foot>*+*{margin-left:8px}',
    '#skv-root .skv-foot button{flex:1;padding:11px;border-radius:13px;border:1px solid rgba(255,255,255,.14);background:rgba(255,255,255,.05);color:#dfe6f5;font-size:13px;cursor:pointer}',
    '#skv-root .skv-empty{padding:26px 8px;color:#8d96a8;font-size:13px;text-align:center}'
  ].join('');

  var MARKUP = [
    '<style>' + CSS + '</style>',
    '<div class="skv-fab" data-act="skv-apps" role="button" aria-label="Open apps on this phone">',
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">',
    '<rect x="3.2" y="3.2" width="7" height="7" rx="2"/><rect x="13.8" y="3.2" width="7" height="7" rx="2"/>',
    '<rect x="3.2" y="13.8" width="7" height="7" rx="2"/><rect x="13.8" y="13.8" width="7" height="7" rx="2"/>',
    '</svg></div>',
    '<div class="skv-sheet">',
    '  <div class="skv-hd"><div class="skv-t">Apps on this phone<span class="skv-sub" id="skv-dev"></span></div>',
    '  <button class="skv-x" id="skv-close" data-act="skv-close" aria-label="Close">&#215;</button></div>',
    '  <div class="skv-searchwrap"><input class="skv-search" id="skv-q" type="search" placeholder="Search apps, or tap the mic" autocomplete="off">',
    '  <button class="skv-mic" id="skv-mic" data-act="skv-voice" aria-label="Search by voice">&#127908;</button></div>',
    '  <div class="skv-body"><div class="skv-grid" id="skv-grid"></div><div class="skv-note" id="skv-note"></div></div>',
    '  <div class="skv-media"><button class="skv-mbtn" data-act="skv-prev">&#9198;</button><button class="skv-mbtn" data-act="skv-play">&#9199;</button>',
    '  <button class="skv-mbtn" data-act="skv-next">&#9197;</button></div>',
    '  <div class="skv-foot"><button id="skv-reload" data-act="skv-reload">Reload app</button><button id="skv-quit" data-act="skv-quit">Exit</button></div>',
    '</div>'
  ].join('');

  function stop(e) { e.stopPropagation(); }

  function mount() {
    if (!document.body || document.getElementById('skv-root')) return;
    root = document.createElement('div');
    root.id = 'skv-root';
    root.innerHTML = MARKUP;
    document.body.appendChild(root);

    fab = root.querySelector('.skv-fab');
    sheet = root.querySelector('.skv-sheet');
    grid = root.querySelector('#skv-grid');
    search = root.querySelector('#skv-q');
    note = root.querySelector('#skv-note');
    devLine = root.querySelector('#skv-dev');

    /* Let our own buttons act first, then keep the tap from the app underneath.
       Bubble phase, not capture: a capture listener here would swallow our own taps. */
    ['pointerdown', 'pointerup', 'pointermove', 'touchstart', 'touchend', 'click', 'mousedown', 'mouseup']
      .forEach(function (ev) { root.addEventListener(ev, stop, false); });

    function on(sel, ev, fn) {
      var el = root.querySelector(sel);
      if (el) el.addEventListener(ev, fn);
      else if (window.console) console.warn('SKV shim: missing ' + sel);
    }
    if (fab) fab.addEventListener('click', openSheet);
    on('#skv-close', 'click', closeSheet);
    on('#skv-reload', 'click', function () { closeSheet(); if (B) B.reload(); });
    on('#skv-quit', 'click', function () { if (B) B.exit(); });
    on('#skv-mic', 'click', toggleVoice);
    on('[data-act="skv-prev"]', 'click', function () { if (B) B.media('prev'); });
    on('[data-act="skv-play"]', 'click', function () { if (B) B.media('play'); });
    on('[data-act="skv-next"]', 'click', function () { if (B) B.media('next'); });
    if (search) search.addEventListener('input', function () { render(search.value); });

    /* The page's hand pointer calls run(el) on any [data-act] it selects, and run()
       flashes that element. Watching for the flash is how a hand selection reaches
       the app drawer without the page needing to know about us. */
    try {
      new MutationObserver(function (records) {
        for (var i = 0; i < records.length; i++) {
          var t = records[i].target;
          if (!t || !t.classList || !t.classList.contains('flash')) continue;
          var act = t.getAttribute('data-act') || '';
          if (act === 'skv-launch' || act === 'skv-app') { if (B) B.launch(t.getAttribute('data-pkg')); closeSheet(); }
          else if (act === 'skv-apps') openSheet();
          else if (act === 'skv-voice') toggleVoice();
          else if (act === 'skv-play' || act === 'skv-next' || act === 'skv-prev') { if (B) B.media(act.slice(4)); }
        }
      }).observe(root, { attributes: true, attributeFilter: ['class'], subtree: true });
    } catch (e) {}
  }

  function openSheet() {
    var wasOpen = sheet.classList.contains('skv-on');
    sheet.classList.add('skv-on');
    if (!apps) { note.textContent = 'Reading the app list from this phone...'; load(0); }
    else if (!wasOpen) { render(search.value); }
  }
  function closeSheet() { sheet.classList.remove('skv-on'); }

  function load(attempt) {
    if (!B) { note.textContent = 'This list needs the installed app. Open SK Vision from your home screen.'; return; }
    var raw = null, parsed = null;
    try { raw = B.list(); } catch (e) { raw = null; }
    try { parsed = raw ? JSON.parse(raw) : null; } catch (e) { parsed = null; }
    if (parsed && parsed.ready) {
      apps = parsed.apps || [];
      lastKey = null;
      if (devLine && parsed.device) devLine.textContent = parsed.device;
      note.textContent = apps.length ? 'Tap an app, or point at it and pinch. This list never leaves your phone.' : 'No launchable apps were found on this device.';
      render('');
      return;
    }
    if (attempt > 40) { note.textContent = 'Could not read the app list.'; return; }
    setTimeout(function () { load(attempt + 1); }, 250);
  }

  var lastKey = null;
  function render(filter) {
    if (!grid) return;
    var q = (filter || '').trim().toLowerCase();
    var key = q + '|' + (apps ? apps.length : -1);
    if (key === lastKey) return;
    lastKey = key;
    grid.innerHTML = '';
    if (!apps) return;
    var shown = 0;
    for (var i = 0; i < apps.length; i++) {
      var a = apps[i];
      if (q && a.label.toLowerCase().indexOf(q) === -1 && a.pkg.toLowerCase().indexOf(q) === -1) continue;
      shown++;
      var btn = document.createElement('button');
      btn.className = 'skv-app';
      btn.type = 'button';
      btn.setAttribute('data-act', 'skv-launch');
      btn.setAttribute('data-pkg', a.pkg);
      if (a.icon) {
        var img = document.createElement('img');
        img.src = a.icon; img.alt = ''; img.loading = 'lazy';
        btn.appendChild(img);
      } else {
        var ph = document.createElement('div');
        ph.className = 'skv-ph';
        ph.textContent = (a.label || '?').charAt(0).toUpperCase();
        btn.appendChild(ph);
      }
      var lbl = document.createElement('span');
      lbl.textContent = a.label;
      btn.appendChild(lbl);
      btn.addEventListener('click', (function (pkg) {
        return function () { if (B) B.launch(pkg); closeSheet(); };
      })(a.pkg));
      grid.appendChild(btn);
    }
    if (q && shown === 0) {
      var empty = document.createElement('div');
      empty.className = 'skv-empty';
      empty.textContent = 'No app matches "' + filter + '".';
      grid.appendChild(empty);
    }
  }

  /* ---------- voice ---------- */

  /* The page holds the microphone for its own capture, and Android gives the mic to one
     client at a time, so the recogniser would get silence while the page still listens.
     We ask the page to let go first and hand it back after. The page-side hook is
     window.addEventListener('skvisionvoicestart' / 'skvisionvoiceend'). */
  function voiceHandover() {
    try { window.dispatchEvent(new CustomEvent('skvisionvoicestart')); } catch (e) {}
  }
  function voiceHandback() {
    try { window.dispatchEvent(new CustomEvent('skvisionvoiceend')); } catch (e) {}
  }
  var voiceWatchdog = 0;
  function startWatchdog() {
    clearTimeout(voiceWatchdog);
    voiceWatchdog = setTimeout(function () {
      if (!pendingVoice) return;
      var r = pendingVoice; pendingVoice = null;
      voiceDone(); voiceHandback(); try { if (B) B.voiceStop(); } catch (e) {}
      r('');
    }, 12000);
  }

  function toggleVoice() {
    if (!B) return;
    if (listening) { try { B.voiceStop(); } catch (e) {} return; }
    var mic = root.querySelector('#skv-mic');
    var r = 'fail';
    try { r = B.voiceStart(); } catch (e) { r = 'fail'; }
    if (r === 'ok') {
      listening = true;
      mic.classList.add('skv-on');
      note.textContent = 'Listening. Say the app name.';
    } else if (r === 'unavailable') {
      note.textContent = 'This phone has no speech recogniser, so voice search is off. Type instead.';
    } else if (r === 'permission') {
      note.textContent = 'Microphone permission is off for SK Vision. Turn it on in Android settings.';
    } else {
      note.textContent = 'Could not start listening. Try again.';
    }
  }
  function voiceDone() { listening = false; var m = root.querySelector('#skv-mic'); if (m) m.classList.remove('skv-on'); }

  window.SKVisionVoice = {
    onPartial: function (text) { if (sheet && sheet.classList.contains('skv-on')) { search.value = text; render(text); } },
    onText: function (text) {
      voiceDone();
      voiceHandback();
      /* the page's voice tile waits on one of these two shapes */
      if (typeof window.skvVoiceResult === 'function') { try { window.skvVoiceResult(text || ''); } catch (e) {} }
      if (pendingVoice) { var r = pendingVoice; pendingVoice = null; r(text || ''); }
      if (!text) return;
      if (sheet && sheet.classList.contains('skv-on')) { search.value = text; render(text); }
      else { window.dispatchEvent(new CustomEvent('skvisionvoice', { detail: { text: text } })); }
      if (B) B.voiceStop();
    },
    onError: function (code) {
      voiceDone();
      voiceHandback();
      if (pendingVoice) { var r = pendingVoice; pendingVoice = null; r(''); }
      if (note) note.textContent = 'Voice search stopped (' + code + ').';
    },
    onEnd: function () { voiceDone(); voiceHandback(); }
  };

  function boot() {
    mount();
    if (!root) { setTimeout(boot, 400); return; }
    load(0);
  }

  window.SKVisionNative = {
    open: function () { if (sheet) openSheet(); },
    close: function () { if (sheet) closeSheet(); },
    available: !!B,
    apps: function () { return apps || []; },
    /* Returns a Promise of the recognised text, and also calls window.skvVoiceResult(text),
       so the page works with either shape. Resolves with '' when the mic is unavailable. */
    voice: function () {
      return new Promise(function (resolve) {
        pendingVoice = resolve;
        if (!B) { pendingVoice = null; resolve(''); return; }
        voiceHandover();
        /* give the page a moment to actually stop its capture before we take the mic */
        setTimeout(function () {
          var r = 'fail';
          try { r = B.voiceStart(); } catch (e) { r = 'fail'; }
          if (r === 'ok') {
            listening = true;
            var m = root && root.querySelector('#skv-mic');
            if (m) m.classList.add('skv-on');
            startWatchdog();
          } else {
            pendingVoice = null;
            voiceHandback();
            if (note && r === 'unavailable') note.textContent = 'This phone has no speech recogniser.';
            resolve('');
          }
        }, 220);
      });
    },
    sound: function () { if (B && B.sound) { try { B.sound(); } catch (e) {} } },
    media: function (what) { if (B) B.media(what); }
  };

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot);
  else boot();
})();
