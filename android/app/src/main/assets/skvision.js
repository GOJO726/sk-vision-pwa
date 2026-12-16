/* SK Vision app shim. Injected by the Android wrapper only.
   Adds one button on top of the web app that opens the list of apps installed on this phone
   and launches them. Everything stays on the device. */
(function () {
  if (window.SKVisionNative) return;

  var B = window.SKVisionAndroid;
  var apps = null;
  var tries = 0;
  var host, shadow, fab, sheet, grid, search, note, sheetBody;

  var CSS = [
    ':host{all:initial}',
    '*{box-sizing:border-box;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,system-ui,sans-serif}',
    '.fab{position:fixed;right:14px;bottom:calc(16px + env(safe-area-inset-bottom,0px));width:56px;height:56px;',
    'border-radius:50%;background:rgba(16,18,26,.86);border:1px solid rgba(94,224,255,.5);color:#5ee0ff;',
    'display:flex;align-items:center;justify-content:center;pointer-events:auto;',
    'box-shadow:0 10px 28px rgba(0,0,0,.55);-webkit-backdrop-filter:blur(10px);backdrop-filter:blur(10px);',
    'touch-action:manipulation;cursor:pointer}',
    '.fab:active{transform:scale(.94)}',
    '.fab svg{width:26px;height:26px;display:block}',
    '.sheet{position:fixed;inset:0;background:rgba(7,8,13,.94);display:none;flex-direction:column;',
    'pointer-events:auto;color:#f4f7ff;-webkit-backdrop-filter:blur(18px);backdrop-filter:blur(18px)}',
    '.sheet.on{display:flex}',
    '.hd{display:flex;align-items:center;gap:10px;padding:calc(14px + env(safe-area-inset-top,0px)) 14px 8px}',
    '.hd .t{flex:1;font-size:17px;font-weight:600;letter-spacing:.2px}',
    '.hd .sub{font-size:11px;color:#8d96a8;font-weight:400;display:block;margin-top:2px}',
    '.x{width:40px;height:40px;border-radius:50%;border:1px solid rgba(255,255,255,.16);',
    'background:transparent;color:#f4f7ff;font-size:20px;line-height:1;cursor:pointer}',
    '.searchwrap{padding:6px 14px 10px}',
    '.search{width:100%;padding:11px 14px;border-radius:14px;border:1px solid rgba(255,255,255,.14);',
    'background:rgba(255,255,255,.06);color:#f4f7ff;font-size:15px;outline:none}',
    '.search::placeholder{color:#7e879a}',
    '.body{flex:1;overflow-y:auto;-webkit-overflow-scrolling:touch;padding:0 10px 20px}',
    '.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(74px,1fr));gap:16px 6px;padding:6px 4px 8px}',
    '.app{display:flex;flex-direction:column;align-items:center;gap:7px;background:none;border:0;',
    'color:#dfe6f5;font-size:11px;text-align:center;padding:4px 2px;border-radius:16px;cursor:pointer;',
    'touch-action:manipulation}',
    '.app:active{background:rgba(94,224,255,.12)}',
    '.app img{width:46px;height:46px;border-radius:12px;background:rgba(255,255,255,.07);display:block}',
    '.app .ph{width:46px;height:46px;border-radius:12px;background:rgba(255,255,255,.1);',
    'display:flex;align-items:center;justify-content:center;font-size:18px;font-weight:600;color:#9fb3c8}',
    '.app span{max-width:76px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}',
    '.note{padding:10px 6px 0;color:#8d96a8;font-size:11.5px;line-height:1.5}',
    '.foot{display:flex;gap:8px;padding:10px 14px calc(14px + env(safe-area-inset-bottom,0px));',
    'border-top:1px solid rgba(255,255,255,.08)}',
    '.foot button{flex:1;padding:11px;border-radius:13px;border:1px solid rgba(255,255,255,.14);',
    'background:rgba(255,255,255,.05);color:#dfe6f5;font-size:13px;cursor:pointer}',
    '.empty{padding:26px 8px;color:#8d96a8;font-size:13px;text-align:center}'
  ].join('');

  var MARKUP = [
    '<div class="fab" part="fab" role="button" aria-label="Open apps on this phone">',
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">',
    '<rect x="3.2" y="3.2" width="7" height="7" rx="2"/>',
    '<rect x="13.8" y="3.2" width="7" height="7" rx="2"/>',
    '<rect x="3.2" y="13.8" width="7" height="7" rx="2"/>',
    '<rect x="13.8" y="13.8" width="7" height="7" rx="2"/>',
    '</svg></div>',
    '<div class="sheet">',
    '  <div class="hd"><div class="t">Apps on this phone<span class="sub" id="dev"></span></div>',
    '  <button class="x" id="close" aria-label="Close">&#215;</button></div>',
    '  <div class="searchwrap"><input class="search" id="q" type="search" placeholder="Search apps" autocomplete="off"></div>',
    '  <div class="body"><div class="grid" id="grid"></div><div class="note" id="note"></div></div>',
    '  <div class="foot"><button id="reload">Reload app</button><button id="quit">Exit</button></div>',
    '</div>'
  ].join('');

  function stop(e) { e.stopPropagation(); }

  function mount() {
    if (!document.body || document.getElementById('skv-native-root')) return;
    host = document.createElement('div');
    host.id = 'skv-native-root';
    host.style.cssText = 'position:fixed;inset:0;pointer-events:none;z-index:2147483000;';
    shadow = host.attachShadow({ mode: 'open' });
    shadow.innerHTML = '<style>' + CSS + '</style>' + MARKUP;
    document.body.appendChild(host);

    fab = shadow.querySelector('.fab');
    sheet = shadow.querySelector('.sheet');
    grid = shadow.getElementById('grid');
    search = shadow.getElementById('q');
    note = shadow.getElementById('note');

    /* Let our own buttons run first, then stop the tap before the app underneath sees it.
       Bubble phase, not capture: a capture listener on the shadow root would swallow the
       tap before it reached the button inside it. */
    ['pointerdown', 'pointerup', 'pointermove', 'touchstart', 'touchend', 'click', 'mousedown', 'mouseup']
      .forEach(function (ev) { shadow.addEventListener(ev, stop, false); });

    fab.addEventListener('click', openSheet);
    shadow.getElementById('close').addEventListener('click', closeSheet);
    shadow.getElementById('reload').addEventListener('click', function () {
      closeSheet();
      if (B) B.reload();
    });
    shadow.getElementById('quit').addEventListener('click', function () {
      if (B) B.exit();
    });
    search.addEventListener('input', function () { render(search.value); });
  }

  function openSheet() {
    sheet.classList.add('on');
    search.value = '';
    if (apps) { render(''); return; }
    note.textContent = 'Reading the app list from this phone...';
    load(0);
  }

  function closeSheet() {
    sheet.classList.remove('on');
  }

  function load(attempt) {
    if (!B) {
      note.textContent = 'This list needs the installed app. Open SK Vision from your home screen.';
      return;
    }
    var raw;
    try { raw = B.list(); } catch (e) { raw = null; }
    var parsed = null;
    try { parsed = raw ? JSON.parse(raw) : null; } catch (e) { parsed = null; }
    if (parsed && parsed.ready) {
      apps = parsed.apps || [];
      var dev = shadow.getElementById('dev');
      if (dev && parsed.device) dev.textContent = parsed.device;
      note.textContent = apps.length
        ? 'Tap any app to open it. This list never leaves your phone.'
        : 'No launchable apps were found on this device.';
      render('');
      return;
    }
    if (attempt > 40) { note.textContent = 'Could not read the app list.'; return; }
    setTimeout(function () { load(attempt + 1); }, 250);
  }

  function render(filter) {
    if (!grid) return;
    var q = (filter || '').trim().toLowerCase();
    grid.innerHTML = '';
    if (!apps) return;
    var shown = 0;
    for (var i = 0; i < apps.length; i++) {
      var a = apps[i];
      if (q && a.label.toLowerCase().indexOf(q) === -1 && a.pkg.toLowerCase().indexOf(q) === -1) continue;
      shown++;
      var btn = document.createElement('button');
      btn.className = 'app';
      btn.type = 'button';
      if (a.icon) {
        var img = document.createElement('img');
        img.src = a.icon;
        img.alt = '';
        img.loading = 'lazy';
        btn.appendChild(img);
      } else {
        var ph = document.createElement('div');
        ph.className = 'ph';
        ph.textContent = (a.label || '?').charAt(0).toUpperCase();
        btn.appendChild(ph);
      }
      var lbl = document.createElement('span');
      lbl.textContent = a.label;
      btn.appendChild(lbl);
      btn.addEventListener('click', (function (pkg) {
        return function () {
          if (B) B.launch(pkg);
          closeSheet();
        };
      })(a.pkg));
      grid.appendChild(btn);
    }
    if (q && shown === 0) {
      var empty = document.createElement('div');
      empty.className = 'empty';
      empty.textContent = 'No app matches "' + filter + '".';
      grid.appendChild(empty);
    }
  }

  function boot() {
    mount();
    if (!host) { setTimeout(boot, 400); return; }
    load(0);
  }

  window.SKVisionNative = {
    open: function () { if (sheet) openSheet(); },
    available: !!B,
    apps: function () { return apps || []; }
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
