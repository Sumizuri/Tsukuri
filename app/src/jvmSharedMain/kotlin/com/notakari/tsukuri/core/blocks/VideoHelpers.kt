package com.notakari.tsukuri.core.blocks

// The helpers of a source with videos. Only sources with the block that finds videos carry them.
internal const val VideoHelpersJs: String = """
Object.assign(T, {
  host(u) { const m = String(u).match(/^[a-z]+:\/\/([^/?#:]+)/i); return m ? m[1].replace(/^www\./, '') : ''; },
  // The video some players carry in their own address, plain or in base64.
  inner(url) {
    for (const part of String(url).split(/[?&#]/).slice(1)) {
      let x = part.slice(part.indexOf('=') + 1);
      try { x = decodeURIComponent(x); } catch (e) {}
      if (/^[A-Za-z0-9+/=]{24,}$/.test(x)) try { x = App.base64Decode(x); } catch (e) {}
      x = x.replace(/^\/\//, 'https://');
      if (/^https?:[^\s"'<>]+$/i.test(x) && T.video(x)) return x;
    }
    return '';
  },
  // Opens a player in the hidden browser, presses play and gives the first video it loads.
  async press(one) {
    const script = '(function(){if(location.href.split("#")[0]!==' + JSON.stringify(one.url.split('#')[0]) + '&&!window.__tsGo){if(document.querySelector("#tsgo"))return}var got=[],over=false,t0=Date.now();window.open=function(){return null};'
      + 'function add(u,sure,kind){try{u=new URL(u,location.href).href}catch(e){return}if(/^https?:/.test(u)&&(sure||/\\.(m3u8|mpd|mp4)(\\?|$)/i.test(u))&&!/preview|sprite|trailer|test-?videos?|big_?buck_?bunny|\\/ads?\\//i.test(u)&&!got.some(function(g){return g.url===u})){got.push({url:u,type:kind||(/\\.m3u8/i.test(u)?"hls":/\\.mpd/i.test(u)?"dash":"")});setTimeout(end,1200)}}'
      + 'function end(){if(over)return;over=true;document.querySelectorAll("video").forEach(function(v){try{v.pause()}catch(e){}});var subs=[].slice.call(document.querySelectorAll("track[src]")).map(function(t){return{url:t.src,label:t.label||t.srclang||"Subtitles",language:t.srclang||undefined}});var frames=[].slice.call(document.querySelectorAll("iframe[src]")).map(function(f){return f.src}).filter(function(u){return/^https?:/.test(u)});window.__reportResult({videos:got,frames:frames,subtitles:subs,agent:navigator.userAgent})}'
      + 'var f=window.fetch;if(f)window.fetch=function(u){return f.apply(this,arguments).then(function(r){var c=r.headers.get("content-type")||"";if(/mpegurl|dash\\+xml/i.test(c))add(r.url,true,/dash/i.test(c)?"dash":"hls");return r})};'
      + 'var o=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(){var x=this;x.addEventListener("load",function(){var c=x.getResponseHeader("content-type")||"";if(/mpegurl|dash\\+xml/i.test(c))add(x.responseURL,true,/dash/i.test(c)?"dash":"hls")});return o.apply(this,arguments)};'
      + 'function look(){if(over)return;performance.getEntriesByType("resource").forEach(function(r){add(r.name)});document.querySelectorAll("video").forEach(function(v){if(v.currentSrc)add(v.currentSrc,true);v.muted=true;try{var p=v.play();if(p&&p.catch)p.catch(function(){})}catch(e){}});'
      + 'if(!got.length&&Date.now()-t0>1500){[".jw-icon-display",".vjs-big-play-button",".plyr__control--overlaid","[class*=play-b]","[id*=play]","[class*=play]","video"].some(function(s){var e;try{e=document.querySelector(s)}catch(x){}if(e&&e.click){e.click();return true}return false})}'
      + 'if(Date.now()-t0>13000)end();else setTimeout(look,700)}look()})()';
    // The site of the player is told where the visitor comes from, as it would be in its frame.
    const html = '<!doctype html><meta name="referrer" content="unsafe-url"><a id="tsgo" href="' + one.url.replace(/"/g, '%22') + '"></a><script>setTimeout(function(){document.getElementById("tsgo").click()},50)</' + 'script>';
    const answer = await App.executeInWebView({ html, baseUrl: one.from, script, beforePageScripts: true, timeoutMs: 22000 });
    return (answer && answer.value) || {};
  },
  // Opens the players a page frames until videos are found, and hands over the players themselves when there are none.
  async streams(v, s) {
    const out = { list: [], embeds: [], seen: {}, todo: [] };
    if (typeof v === 'function') T.scan(v.__html, v.__url, '', out, s.css);
    else for (const x of Array.isArray(v) ? v : [v]) { const o = x && typeof x === 'object' ? x : { url: x }; if (T.filled(o.url)) T.lead(T.url(o.url), BASE + '/', o.server || o.name || '', out, o); }
    for (let deep = 0; deep < s.depth && out.todo.length; deep++) {
      await Promise.all(out.todo.splice(0, 10).map(async (one) => {
        const had = out.list.length;
        try {
          const got = await T.load(one.url, { headers: { Referer: one.from } });
          const text = typeof got.data === 'string' ? got.data : JSON.stringify(got.data);
          // Some addresses give the playlist itself without saying so in their name.
          if (/^\s*#EXTM3U/.test(text) || /^\s*(<\?xml[^>]*>\s*)?<MPD/.test(text)) T.found(one.url, one.from, one.server, out, { type: /^\s*#/.test(text) ? 'hls' : 'dash' });
          else T.scan(text, one.url, one.server, out, '');
        } catch (e) { one.failed = true; }
        if (out.list.length === had) out.embeds.push(one);
      }));
    }
    // Players that build their video while they run are opened for real, a few at most.
    const asked = out.embeds.concat(out.todo).slice(0, 4);
    // A page whose own player stays empty until play is pressed.
    if (!asked.length && v && v.__url) asked.push({ url: v.__url, from: BASE + '/', server: '', own: true });
    if (!out.list.length && s.press) for (const one of asked) {
      const got = await T.press(one).catch(() => ({}));
      if (one.own && !(got.videos || []).length) (got.frames || []).filter((u) => !/youtube|google|disqus|facebook|recaptcha|\/ads?[/.]/i.test(u)).slice(0, 2).forEach((u) => { asked.push({ url: u, from: one.url, server: T.host(u) }); out.embeds.push({ url: u, from: one.url, server: T.host(u) }); });
      const root = (one.url.match(/^[a-z]+:\/\/[^/]+/i) || [BASE])[0] + '/';
      // A playlist holds every quality, so it comes before a file.
      const best = (got.videos || []).sort((a, b) => (b.type ? 1 : 0) - (a.type ? 1 : 0))[0];
      if (best) T.found(best.url, root, one.server || T.host(one.url), out, { type: best.type, subtitles: got.subtitles, agent: got.agent });
      if (out.list.length > 1) break;
    }
    if (out.list.length || !s.embeds) return out.list;
    return out.embeds.concat(out.todo).map((x) => ({ type: 'embed', url: x.url, quality: 'Auto', server: x.server || T.host(x.url), headers: { Referer: x.from } }));
  },
  video(u) { return /\.(m3u8|mpd|mp4|mkv|webm)(\?|$)/i.test(u) && !T.fake(u); },
  // Trailers, adverts, and the free test clips some players show to programs.
  fake(u) { return /trailer|preview|sample|sprite|test-?videos?\b|big_?buck_?bunny|\/ads?\//i.test(u); },
  // An address that was found: a video goes into the list, and a player waits to be opened.
  lead(url, from, server, out, more) {
    if (!/^https?:/i.test(url) || out.seen[url]) return;
    if (/youtube|youtu\.be|google|facebook|twitter|disqus|doubleclick|recaptcha|analytics/i.test(T.host(url))) return;
    out.seen[url] = true;
    const inner = T.inner(url);
    if (inner) { if (!out.seen[inner]) { out.seen[inner] = true; T.found(inner, from, server, out, more); } return; }
    if (!T.video(url)) { out.todo.push({ url, from, server }); return; }
    T.found(url, from, server, out, more);
  },
  found(url, from, server, out, more) {
    const high = (more && more.quality) || (url.match(/(?:^|[^0-9])((?:2160|1440|1080|720|480|360|240)p?)(?=[^0-9]|$)/i) || [])[1];
    const list = /\.m3u8/i.test(url) || (more && more.type === 'hls');
    const quality = list && !(more && more.quality) ? 'Auto' : high ? String(high).replace(/^(\d+)$/, '$1p') : 'Auto';
    const item = { url, quality, server: server || T.host(from), headers: Object.assign({ Referer: from }, more && more.agent ? { 'User-Agent': more.agent } : {}), subtitles: (more && more.subtitles) || [] };
    if (/\.mkv(\?|$)/i.test(url)) item.type = 'mkv';
    else if (more && more.type) item.type = more.type;
    out.list.push(item);
  },
  // Reads one page: its video parts, the addresses in its scripts, its subtitles, and the players in it.
  scan(html, at, server, out, css) {
    const ${'$'} = cheerio.load(html);
    const root = (at.match(/^[a-z]+:\/\/[^/]+/i) || [BASE])[0];
    const from = root === T.origin() ? BASE + '/' : root + '/';
    const full = (x) => { const u = String(x || '').trim(); return /^https?:/i.test(u) ? u : u.indexOf('//') === 0 ? root.split(':')[0] + ':' + u : u.charAt(0) === '/' ? root + u : T.join(at, u); };
    const had = out.list.length;
    ${'$'}('video, video source, audio source').each((_, e) => { const u = ${'$'}(e).attr('src') || ${'$'}(e).attr('data-src'); if (u && T.video(full(u))) T.lead(full(u), from, server, out, { quality: ${'$'}(e).attr('size') || ${'$'}(e).attr('label') || ${'$'}(e).attr('res') }); });
    let text = html;
    ${'$'}('script').each((_, e) => { const plain = T.unpack(${'$'}(e).html() || ''); if (plain) text += '\n' + plain; });
    text = text.replace(/\\u002[fF]/g, '/').replace(/\\+\//g, '/').replace(/\\u0026/g, '&').replace(/&amp;/g, '&');
    (text.match(/atob\(\s*["'][A-Za-z0-9+/=]{24,}["']\s*\)/g) || []).forEach((x) => { try { text += '\n"' + App.base64Decode(x.replace(/^.*?["']|["'].*$/g, '')) + '"'; } catch (e) {} });
    const found = /(["'])((?:https?:)?\/[^"'\s<>]+?\.(?:m3u8|mpd|mp4|mkv)(?:\?[^"'\s<>]*)?)\1|(https?:\/\/[^"'\s<>()]+?\.(?:m3u8|mpd|mp4|mkv)(?![\w.-])(?:\?[^"'\s<>()]*)?)/gi;
    for (let m = found.exec(text); m; m = found.exec(text)) {
      const u = full(m[2] || m[3]);
      const near = text.slice(found.lastIndex, found.lastIndex + 120).split('}')[0].match(/["']?(?:label|quality|size|res|height)["']?\s*[:=]\s*["']?(\d{3,4})p?/i) || text.slice(Math.max(0, m.index - 80), m.index).split('{').pop().match(/["']?(?:label|quality|size|res|height)["']?\s*[:=]\s*["']?(\d{3,4})p?/i);
      if (T.video(u)) T.lead(u, from, server, out, near ? { quality: near[1] + 'p' } : null);
    }
    const subs = [];
    const sub = (u, label, language) => { if (u && !/thumb|sprite|storyboard|preview/i.test(u + ' ' + label) && !subs.some((x) => x.url === full(u))) subs.push(Object.assign({ url: full(u), label: label || language || 'Subtitles' }, language ? { language } : {})); };
    ${'$'}('track[src]').each((_, e) => { if (!/metadata|thumbnails/i.test(${'$'}(e).attr('kind') || '')) sub(${'$'}(e).attr('src'), ${'$'}(e).attr('label'), ${'$'}(e).attr('srclang')); });
    const lines = /\{[^{}]*?["']([^"'\s]+\.(?:vtt|srt|ass)(?:\?[^"'\s]*)?)["'][^{}]*\}/gi;
    for (let m = lines.exec(text); m; m = lines.exec(text)) { const name = m[0].match(/(?:label|name|title)["']?\s*:\s*["']([^"']+)/i), lang = m[0].match(/(?:srclang|language|lang)["']?\s*:\s*["']([a-z]{2,3}(?:-\w+)?)["']/i); sub(m[1], name ? name[1] : '', lang ? lang[1] : ''); }
    if (subs.length) out.list.slice(had).forEach((x) => { x.subtitles = x.subtitles.concat(subs); });
    // Players named in a script: the frames it writes, and lists of servers.
    const names = /<iframe[^>]+?src=\\?["']([^"'\\\s]+)|(["'])((?:https?:)?\/\/[^"'\s<>\\]+?\/(?:e|v|f|d|embed|player|watch|play|video)[\/\-.?][^"'\s<>\\]*)\2/gi;
    let scripts = '';
    ${'$'}('script').each((_, e) => { const own = ${'$'}(e).html() || ''; scripts += '\n' + own + '\n' + T.unpack(own); });
    scripts = scripts.replace(/\\u002[fF]/g, '/').replace(/\\+\//g, '/').replace(/&amp;/g, '&');
    for (let m = names.exec(scripts), n = 0; m && n < 20; m = names.exec(scripts), n++) {
      const u = full(m[1] || m[3]);
      if (/\.(js|css|png|jpe?g|webp|gif|svg|json|xml|vtt|srt)(\?|$)/i.test(u) || T.host(u) === T.host(BASE) && !m[1]) continue;
      const said = scripts.slice(Math.max(0, m.index - 60), m.index).match(/["']([\w .-]{2,24})["']\s*[,:]\s*(?:["']?\w+["']?\s*:\s*)?$/);
      T.lead(u, from, server || (said && !/^(url|src|link|file|code|embed)$/i.test(said[1]) ? said[1] : ''), out);
    }
    if (css) ${'$'}(css).each((_, e) => { const u = T.held(${'$'}, e); if (u) T.lead(full(u), from, ${'$'}(e).text().replace(/\s+/g, ' ').trim().slice(0, 40), out); });
    ${'$'}('iframe, embed').each((_, e) => { const u = ['data-src', 'data-lazy-src', 'data-litespeed-src', 'src'].map((n) => ${'$'}(e).attr(n)).find((x) => x && !/^(about|javascript|data):/i.test(x)); if (u) T.lead(full(u), from, server, out); });
  },
  // The address a server button holds, plain, in base64, or inside the HTML of a frame.
  held(${'$'}, e) {
    const all = Object.keys(e.attribs || {}).filter((n) => n === 'href' || n === 'value' || n.indexOf('data-') === 0).map((n) => e.attribs[n]).concat(${'$'}(e).find('a').first().attr('href'));
    for (let x of all) {
      if (!x || x.charAt(0) === '#') continue;
      if (/^[A-Za-z0-9+/=]{24,}$/.test(x)) try { x = App.base64Decode(x); } catch (err) {}
      const frame = x.match(/<iframe[^>]+src=["']([^"']+)/i);
      if (frame) return frame[1];
      if (/^(https?:)?\/\/|^\//i.test(x)) return x;
    }
    return '';
  },
  // Scripts that were packed to make them small, as text again.
  unpack(code) {
    const all = /\}\s*\(\s*'((?:[^'\\]|\\.)*)'\s*,\s*(\d+)\s*,\s*\d+\s*,\s*'((?:[^'\\]|\\.)*)'\s*\.split\('\|'\)/g;
    let out = '';
    for (let m = all.exec(code); m; m = all.exec(code)) out += T.words(m) + '\n';
    return out;
  },
  words(m) {
    const digits = '0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ', base = Number(m[2]), words = m[3].split('|');
    return m[1].replace(/\\+(['"])/g, '$1').replace(/\b\w+\b/g, (w) => { let n = 0; for (const c of w) { const d = digits.indexOf(c); if (d < 0 || d >= base) return w; n = n * base + d; } return words[n] || w; });
  },
  videos(v) {
    const list = (Array.isArray(v) ? v : []).map((x) => (typeof x === 'string' ? { url: x } : x)).filter((x) => x && x.url)
      .map((x) => Object.assign({ quality: 'Auto', headers: { Referer: BASE + '/' } }, x, { url: T.url(x.url) }));
    if (!list.length) throw new Error('No video was found for this episode');
    const high = (x) => (x.type === 'embed' ? -1 : x.type === 'hls' || /\.m3u8/i.test(x.url) ? 9999 : Number((String(x.quality).match(/\d+/) || [0])[0]));
    return list.sort((a, b) => high(b) - high(a));
  },
});
"""
