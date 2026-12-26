package com.notakari.tsukuri.core.blocks

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

// The script put into a picked page. With a server it talks to Tsukuri over the local address, without one the site window reads its queue.
object PickScript {
    fun make(server: String?, version: Int, seq: Int, reveal: List<String> = emptyList(), ask: String = "", bar: Boolean = true): String = Body
        .replace("SHOWBAR", bar.toString())
        .replace("REVEALS", buildJsonArray { reveal.forEach { add(JsonPrimitive(it)) } }.toString())
        .replace("FIRSTASK", JsonPrimitive(ask).toString())
        .replace("SERVER", server?.let { JsonPrimitive(it).toString() } ?: "null")
        .replace("VERSION", version.toString())
        .replace("SEQ", seq.toString())

    // A bar on top says what Tsukuri wants next. A click answers it, a right click opens every choice for the part.
    private const val Body = """
(function () {
  if (window.__tsPickOn) return; window.__tsPickOn = true; window.__tsPicks = window.__tsPicks || [];
  var server = SERVER, V = VERSION, S = SEQ, R = REVEALS, ASK = FIRSTASK, BAR = SHOWBAR;
  var font = 'font:13px Segoe UI,-apple-system,system-ui,sans-serif;';
  function send(o) { if (server) { var x = new XMLHttpRequest(); x.open('POST', server + '/event'); x.send(JSON.stringify(o)); } else window.__tsPicks.push(o); }
  function mine(t) { return t && t.closest && t.closest('#__ts_menu, #__ts_bar, #__ts_say'); }
  var box = document.createElement('div');
  box.style.cssText = 'position:fixed;pointer-events:none;z-index:2147483646;border:2px solid #6EA8FE;background:rgba(110,168,254,.14);border-radius:3px;display:none';
  var bar = document.createElement('div'); bar.id = '__ts_bar';
  bar.style.cssText = 'position:fixed;left:50%;bottom:12px;transform:translateX(-50%);max-width:92vw;z-index:2147483647;display:flex;align-items:center;gap:10px;background:#1B2A44;color:#F2F5FA;' + font + 'padding:9px 12px;border-radius:9px;border:1px solid #6EA8FE;box-shadow:0 6px 20px rgba(0,0,0,.45)';
  var askText = document.createElement('div'); askText.style.cssText = 'font-weight:600';
  function button(label, act) {
    var b = document.createElement('button'); b.textContent = label;
    b.style.cssText = 'background:#2A2C31;color:#ECECEF;border:1px solid #3A3D44;border-radius:6px;padding:3px 10px;' + font + 'cursor:pointer;white-space:nowrap';
    b.onclick = function (e) { e.preventDefault(); e.stopPropagation(); act(b); }; return b;
  }
  var skip = button('Skip', function () { send({ skip: true }); });
  bar.appendChild(askText); bar.appendChild(skip);
  if (server) bar.appendChild(button('Show hidden parts', function (b) { revealAll(); b.textContent = 'Hidden parts shown'; }));
  var say = document.createElement('div'); say.id = '__ts_say';
  say.style.cssText = 'position:fixed;left:50%;bottom:' + (BAR ? 64 : 16) + 'px;transform:translateX(-50%);z-index:2147483647;' + font + 'padding:8px 14px;border-radius:8px;display:none;box-shadow:0 6px 20px rgba(0,0,0,.45)';
  function setAsk(text) {
    ASK = text || '';
    askText.textContent = ASK ? ASK : 'Done here. Right-click any part to see every choice for it.';
    askText.style.fontWeight = ASK ? '600' : '400';
    skip.style.display = ASK ? '' : 'none';
  }
  var sayTimer = null;
  function setSay(text, ok) {
    say.textContent = text; say.style.display = 'block';
    say.style.background = ok ? '#173A2A' : '#3F1D1D'; say.style.color = ok ? '#C9F2DC' : '#FFD2D2';
    say.style.border = '1px solid ' + (ok ? '#5BD49A' : '#E5484D');
    clearTimeout(sayTimer); sayTimer = setTimeout(function () { say.style.display = 'none'; }, 4000);
  }
  function unhide(el) {
    for (var x = el; x && x !== document.documentElement; x = x.parentElement) {
      var s = getComputedStyle(x);
      if (s.display === 'none') x.style.setProperty('display', x.tagName === 'LI' ? 'list-item' : (/^(A|SPAN|IMG|B|I|EM|STRONG)$/.test(x.tagName) ? 'inline-block' : 'block'), 'important');
      if (s.visibility === 'hidden') x.style.setProperty('visibility', 'visible', 'important');
      if (s.opacity === '0') x.style.setProperty('opacity', '1', 'important');
    }
  }
  function reveal() { R.forEach(function (css) { try { var l = document.querySelectorAll(css); for (var k = 0; k < l.length && k < 300; k++) unhide(l[k]); } catch (e) {} }); }
  function revealAll() {
    var skipCss = 'nav,header,form,[role=dialog],.modal,[class*=modal],[class*=popup],[class*=menu],[class*=drawer],script,style,template,noscript,svg,#__ts_menu,#__ts_bar,#__ts_say';
    var all = document.body.querySelectorAll('*'), n = 0;
    for (var k = 0; k < all.length && n < 400; k++) {
      var el = all[k];
      if (getComputedStyle(el).display !== 'none' || el.closest(skipCss)) continue;
      if (el.querySelector('img') || (el.textContent || '').trim().length >= 20) { unhide(el); n++; }
    }
  }
  function add() {
    if (!document.body) { setTimeout(add, 100); return; }
    document.body.appendChild(box); if (BAR) document.body.appendChild(bar); document.body.appendChild(say);
    setAsk(ASK);
    if (server) reveal();
  }
  add();
  document.addEventListener('mouseover', function (e) {
    if (mine(e.target)) { box.style.display = 'none'; return; }
    var r = e.target.getBoundingClientRect();
    box.style.display = 'block'; box.style.left = r.left + 'px'; box.style.top = r.top + 'px'; box.style.width = r.width + 'px'; box.style.height = r.height + 'px';
  }, true);
  function print(t, menu) {
    var a = t.closest('a'), img = t.tagName === 'IMG' ? t : (t.querySelector && !t.innerText ? t.querySelector('img') : null);
    return { tag: t.tagName.toLowerCase(), id: t.id || '', cls: typeof t.className === 'string' ? t.className : '',
      text: ((t.innerText || '').trim() || (t.textContent || '').replace(/\s+/g, ' ').trim()).slice(0, 200), href: (a && a.href) || '', menu: menu,
      src: img ? (img.getAttribute('data-ts-src') || img.getAttribute('data-src') || img.getAttribute('data-lazy-src') || img.currentSrc || img.src || '') : '' };
  }
  function grab(e, menu) {
    if (mine(e.target)) return;
    e.preventDefault(); e.stopPropagation();
    window.__tsX = e.clientX; window.__tsY = e.clientY;
    send(print(e.target, menu));
    box.style.borderColor = '#5BD49A';
    var old = document.getElementById('__ts_menu'); if (old) old.remove();
  }
  document.addEventListener('click', function (e) { grab(e, !ASK); }, true);
  document.addEventListener('contextmenu', function (e) { grab(e, true); }, true);
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') { var m = document.getElementById('__ts_menu'); if (m) m.remove(); } }, true);
  function showMenu(list, note) {
    box.style.borderColor = '#6EA8FE';
    var old = document.getElementById('__ts_menu'); if (old) old.remove();
    var m = document.createElement('div'); m.id = '__ts_menu';
    var x = Math.max(8, Math.min(window.__tsX || 40, innerWidth - 368)), y = Math.max(60, Math.min((window.__tsY || 40) + 10, innerHeight - 140));
    m.style.cssText = 'position:fixed;z-index:2147483647;left:' + x + 'px;top:' + y + 'px;box-sizing:border-box;width:' + Math.min(360, innerWidth - 16) + 'px;max-height:60vh;overflow:auto;background:#18191C;color:#ECECEF;' + font + 'border:1px solid #3A3D44;border-radius:8px;box-shadow:0 8px 24px rgba(0,0,0,.5);padding:4px';
    var head = document.createElement('div'); head.style.cssText = 'padding:6px 9px;color:#8A8D95;font-size:11px';
    head.textContent = note || (list.length ? 'Pick what this part is' : 'Nothing fits this part here'); m.appendChild(head);
    list.forEach(function (s, i) {
      var row = document.createElement('div'); row.style.cssText = 'padding:7px 9px;border-radius:6px;cursor:pointer';
      row.onmouseenter = function () { row.style.background = '#2A2C31'; }; row.onmouseleave = function () { row.style.background = ''; };
      var t = document.createElement('div'); t.textContent = s.title; t.style.fontWeight = '600';
      var d = document.createElement('div'); d.textContent = s.sample; d.style.cssText = 'color:#A2A5AD;margin-top:2px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis';
      row.appendChild(t); if (s.sample) row.appendChild(d);
      row.addEventListener('click', function (e) { e.preventDefault(); e.stopPropagation(); send({ choose: i }); m.remove(); });
      m.appendChild(row);
    });
    document.body.appendChild(m);
  }
  window.__tsUpdate = function (m) {
    box.style.borderColor = '#6EA8FE';
    if ('ask' in m) setAsk(m.ask);
    if (m.say) setSay(m.say, m.ok);
    if (m.list) showMenu(m.list, m.note);
    if (m.revealAll) revealAll();
  };
  if (server) {
    setInterval(function () {
      var x = new XMLHttpRequest(); x.open('GET', server + '/menu?v=' + V + '&s=' + S);
      x.onload = function () { try { var m = JSON.parse(x.responseText); if (m.reload) { location.reload(); return; } if (m.seq > S) { S = m.seq; window.__tsUpdate(m); } } catch (e) {} };
      x.send();
    }, 350);
  }
})()
"""
}
