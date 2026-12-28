package com.notakari.tsukuri.core.blocks

// The small helpers every made index.js carries. Plain ES2017, so it runs in every app that reads the format.
internal const val HelpersJs: String = """
const T = {
  origin() { const m = BASE.match(/^[a-z]+:\/\/[^/]+/i); return m ? m[0] : BASE; },
  url(u) {
    u = String(u === undefined || u === null ? '' : u).trim();
    if (!u || /^[a-z][a-z0-9+.-]*:/i.test(u)) return u;
    if (u.indexOf('//') === 0) return (BASE.match(/^[a-z]+:/i) || ['https:'])[0] + u;
    if (u.charAt(0) === '/') return T.origin() + u;
    if (u.charAt(0) === '?') return BASE + u;
    return BASE + '/' + u.replace(/^\.\//, '');
  },
  join(at, u) {
    u = String(u || '').trim();
    if (!u || /^[a-z][a-z0-9+.-]*:/i.test(u) || u.charAt(0) === '/') return T.url(u);
    const plain = String(at).split('#')[0].split('?')[0];
    return u.charAt(0) === '?' ? plain + u : plain.slice(0, plain.lastIndexOf('/') + 1) + u.replace(/^\.\//, '');
  },
  asked(r, metadata) {
    const ids = (list) => (Array.isArray(list) ? list : []).map((x) => (x && typeof x === 'object' ? x.id : x)).filter((x) => T.filled(x)).map(String);
    const genres = ids(r.includedTags);
    return { query: r.title || '', page: (metadata && metadata.page) || 1, feed: T.feed(r.feed), genre: genres[0] || '', genres, without: ids(r.excludedTags), sort: r.sortId || '' };
  },
  feed(id) { const f = FEEDS.find((x) => x.id === id) || FEEDS[0] || { id: '' }; return f.path || f.id; },
  get(x, path) {
    if (!path) return x;
    const at = String(path).split('.');
    for (let i = 0; i < at.length; i++) {
      if (x === undefined || x === null) return undefined;
      // A star goes over every item of a list.
      if (at[i] === '*') return (Array.isArray(x) ? x : Object.values(x)).map((y) => T.get(y, at.slice(i + 1).join('.'))).reduce((all, y) => all.concat(y === undefined ? [] : y), []);
      // A part like type=cover takes the item of a list that says so.
      const named = Array.isArray(x) && at[i].indexOf('=') > 0 ? at[i].split('=') : null;
      x = named ? x.find((y) => y && String(y[named[0]]) === named[1]) : x[at[i]];
    }
    return x;
  },
  piece(x, path) {
    if (typeof x !== 'string') return T.get(x, path);
    const parts = x.split('?')[0].replace(/^[a-z]+:\/\/[^/]+/i, '').split('/').filter((p) => p);
    const last = parts[parts.length - 1] || '';
    if (path === 'last') return last;
    // The folder the address lies in.
    if (path === 'up') return '/' + parts.slice(0, -1).join('/');
    // The two sides of the first dash, such as the number and the name in 42-some-title.
    if (path === 'head') return last.split('-')[0];
    if (path === 'tail') return last.slice(last.indexOf('-') + 1);
    if (path === 'num') return ((parts[parts.length - 1] || '').match(/\d+/g) || []).pop();
    return parts[Number(path) - 1];
  },
  // A value as an address can hold it. One the site wrote itself is already in that form.
  safe(x) { const s = String(x); return /%[0-9a-f]{2}/i.test(s) ? s : encodeURI(s).replace(/&/g, '%26').replace(/\+/g, '%2B').replace(/#/g, '%23'); },
  // A part like genre={genre} goes away when nothing was picked, and one like genre[]={genre} is there once for every pick.
  picked(text, input) {
    let gone = false;
    const out = String(text || '').replace(/(^|[?&])([^?&=]+)=\{(genre|genres|without|sort)\}(?=&|$)/g, (all, mark, name, key) => {
      const x = input[key], many = key === 'genre' ? input.genres : key === 'without' ? x : null;
      if (many && many.length && /(\[\]|%5B%5D)$/i.test(name)) return mark + many.map((y) => name + '=' + T.safe(y)).join('&');
      if (x && x.length) return mark + name + '=' + (key === 'genres' || key === 'without' ? x.map(T.safe).join(',') : T.safe(x));
      gone = true;
      return mark === '?' ? '?' : '';
    });
    return gone ? out.replace('?&', '?').replace(/^&|\?$/g, '') : out;
  },
  // The body of a call that sends JSON. Only the known names are filled, since the JSON has braces of its own.
  fillJson(text, input, v) {
    return String(text).replace(/\{(base|query|page|skip|feed|id|chapter|genre|sort|value|saved)(?:\.([\w.]+))?\}/g, (all, key, path) => JSON.stringify(key === 'query' ? String(input.query || '') : decodeURI(T.fill(all, input, v))).slice(1, -1));
  },
  fill(text, input, v) {
    return T.picked(text, input).replace(/\{(\w+)(?:\.([\w.]+))?\}/g, (all, key, path) => {
      if (key === 'base') return BASE;
      if (key === 'skip') return String((Number(input.page || 1) - 1) * Number(path || 20));
      if (key === 'query') return encodeURIComponent(input.query || '');
      if (key === 'genre' || key === 'sort') return T.safe(input[key] || '');
      if (key === 'genres' || key === 'without') return (input[key] || []).map(T.safe).join(',');
      const x = key === 'value' ? T.get(v, path) : path ? T.piece(input[key], path) : input[key];
      return x === undefined || x === null ? '' : String(x);
    });
  },
  async load(url, o) {
    const key = (o.post ? 'POST ' : 'GET ') + url + (o.body ? ' ' + o.body : '') + (o.browser ? ' browser' : '') + (o.headers ? ' ' + JSON.stringify(o.headers) : '');
    const cache = globalThis.__tsCache;
    if (cache && cache[key]) return cache[key];
    let got;
    if (o.browser) {
      // Ready when the wanted part is there, or else once the page has stopped growing.
      const script = '(function(){var s=' + JSON.stringify(o.wait || '') + ',t0=Date.now(),size=-1,since=t0;function w(){var t=Date.now(),n=document.documentElement.outerHTML.length,there=false;if(n!==size){size=n;since=t}try{there=s&&document.querySelector(s)}catch(e){}if((there&&(t-since>200||t-t0>5000))||t-since>(s?6000:1500)||t-t0>14000){var media=performance.getEntriesByType("resource").map(function(r){return r.name}).filter(function(n){return /\\.(m3u8|mpd|mp4)(\\?|$)/i.test(n)});window.__reportResult(document.documentElement.outerHTML+(media.length?"<script>/*"+media.join(" ")+" */</"+"script>":""))}else{setTimeout(w,200)}}w()})()';
      const answer = await App.executeInWebView({ url, script, timeoutMs: 30000 });
      if (answer && answer.error) throw new Error('The browser could not open ' + url + ': ' + answer.error);
      const html = answer ? answer.value : null;
      got = { status: 200, data: typeof html === 'string' ? html : JSON.stringify(html) };
    } else {
      const type = /^\s*[{[]/.test(o.body || '') ? 'application/json' : 'application/x-www-form-urlencoded';
      const headers = Object.assign(o.post ? { 'Content-Type': type, 'X-Requested-With': 'XMLHttpRequest' } : {}, o.headers || {});
      const response = await requests.schedule(App.createRequest({ url, method: o.post ? 'POST' : 'GET', headers, body: o.post ? o.body : undefined }));
      got = { status: response.status, data: response.data };
    }
    if (got.status >= 400) throw new Error('HTTP ' + got.status + ' for ' + url);
    if (cache) { globalThis.__tsFresh = globalThis.__tsFresh || {}; globalThis.__tsFresh[key] = got; }
    return got;
  },
  page(url, status, data) {
    const ${'$'} = cheerio.load(data);
    ${'$'}.__url = url; ${'$'}.__status = status; ${'$'}.__html = data;
    return ${'$'};
  },
  async fetch(s, input, v) {
    const from = input.query ? s.url : (s.genre && T.test(v, null, input, 'genre') ? s.genre : s.sort && input.sort ? s.sort : s.empty) || s.url;
    // The pages that are joined are counted for themselves, not by the page of the list that is open.
    const given = (n) => Object.assign({}, input, s.all ? { n, page: n } : { n });
    const at = (n) => T.url(T.fill(from, given(n), v));
    const more = {};
    String(s.headers || '').split('\n').forEach((x) => { const i = x.indexOf(':'); if (i > 0) more[x.slice(0, i).trim()] = T.fill(x.slice(i + 1).trim(), input, v); });
    const send = (n) => (!s.body ? '' : /^\s*[{[]/.test(s.body) ? T.fillJson(s.body, input, v) : T.fill(s.body, given(n), v));
    const body = send(1);
    const opts = { post: s.post, body, browser: s.browser, wait: s.wait, headers: Object.keys(more).length ? more : undefined };
    const read = (got) => T.markup(typeof got.data === 'string' ? got.data : JSON.stringify(got.data), s.read);
    let url = at(1);
    let got;
    try { got = await T.load(url, opts); } catch (e) {
      // Some sites know their first page only by the address without a number.
      const bare = url.replace(/\/page\/1(?=\/|\?|$)/, '').replace(/([?&])paged?=1(&|$)/, (all, a, b) => (b ? a : ''));
      if (bare === url || !/^HTTP 4/.test(e.message)) throw e;
      got = await T.load(url = bare, opts);
    }
    let data = read(got);
    if (s.read === 'json') return s.all ? T.jpages(s, opts, at, url, JSON.parse(data)) : JSON.parse(data);
    if (s.read === 'text') return data;
    if (!s.all) return T.page(url, got.status, data);
    // Once there are more than two pages, the next few are asked for together.
    const asked = {};
    // The number of the page can also be in what is sent along.
    const get = (u, b) => asked[u + b] || (asked[u + b] = T.load(u, Object.assign({}, opts, { body: b })));
    const marks = (h) => h.match(/(?:src|href)=["'][^"']+/g) || [];
    const known = new Set(marks(data));
    const first = url, seen = {};
    let sent = body;
    seen[url + body] = true;
    let last = data;
    for (let n = 2; n <= s.all; n++) {
      if (s.next) {
        const href = T.page(url, 200, last)(s.next).first().attr('href');
        url = href ? T.join(url, href) : '';
      } else {
        url = at(n);
        sent = send(n);
        if (n > 2) for (let k = n + 1; k < Math.min(n + 4, s.all + 1); k++) get(at(k), send(k)).catch(() => {});
      }
      if (!url || seen[url + sent]) break;
      seen[url + sent] = true;
      let more;
      try { more = read(await get(url, sent)); } catch (e) { if (s.next) throw e; break; }
      if (more === last) break;
      // Past the end some sites show their last page again, which has nothing that was not seen before.
      const parts = marks(more);
      if (parts.length && parts.every((x) => known.has(x))) break;
      parts.forEach((x) => known.add(x));
      last = more;
      data += more;
    }
    return T.page(first, got.status, data);
  },
  // Some calls answer with JSON that has the HTML of the page in it.
  markup(text, read) {
    if (read !== 'html' || !/^\s*\{/.test(text)) return text;
    try {
      const o = JSON.parse(text);
      const parts = Object.values(o).concat(o.data && typeof o.data === 'object' ? Object.values(o.data) : []).filter((x) => typeof x === 'string' && /<\w+[\s>]/.test(x));
      return parts.length ? parts.join('\n') : text;
    } catch (e) { return text; }
  },
  // The pages of a list that comes as JSON, one after the other in an array. next is how the address of the next one is made: name=path of the mark in the answer.
  async jpages(s, opts, at, url, first) {
    const all = [first];
    const [name, path] = String(s.next || '').split('=');
    const rows = (x) => (Array.isArray(x) ? x.length : x && typeof x === 'object' ? Math.max(0, ...Object.values(x).map(rows)) : 0);
    const size = Number((/\{skip\.(\d+)\}/.exec(s.url + s.body) || [])[1] || 0);
    for (let n = 2; n <= s.all; n++) {
      if (size && rows(all[all.length - 1]) < size) break;
      const mark = path ? T.get(all[all.length - 1], path) : '';
      if (path && !T.filled(mark)) break;
      let got;
      try { got = (await T.load(path ? url + (url.indexOf('?') < 0 ? '?' : '&') + name + '=' + encodeURIComponent(mark) : at(n), opts)).data; } catch (e) { if (path) throw e; break; }
      const page = typeof got === 'string' ? JSON.parse(got) : got;
      if (JSON.stringify(page) === JSON.stringify(all[all.length - 1])) break;
      all.push(page);
      if (!rows(page)) break;
    }
    return all;
  },
  pick(${'$'}, root, css) {
    if (!css) return root ? ${'$'}(root) : ${'$'}.root();
    return root ? ${'$'}(root).find(css) : ${'$'}(css);
  },
  filled(x) { return x !== undefined && x !== null && x !== ''; },
  one(${'$'}, node, f) {
    if (f.fields && f.fields.length) return T.row((g) => T.take(${'$'}, node, g), f.fields);
    const n = ${'$'}(node);
    switch (f.take) {
      case 'own': return n.contents().filter((_, c) => c.type === 'text').text().replace(/\s+/g, ' ').trim();
      case 'html': return (n.html() || '').trim();
      case 'link': return n.attr('href') || n.find('a').first().attr('href');
      case 'image': {
        const img = n.is('img') ? n : n.find('img').first();
        const names = ['data-src', 'data-lazy-src', 'data-original', 'data-lazy', 'data-cfsrc', 'data-url', 'data-image'];
        for (const name of names) { const x = (img.attr(name) || '').trim(); if (x && !/^data:/.test(x)) return x; }
        const set = (img.attr('data-srcset') || img.attr('srcset') || '').trim().split(/\s+/)[0];
        return set && !/^data:/.test(set) ? set.replace(/,$/, '') : (img.attr('src') || '').trim();
      }
      case 'attr': return n.attr(f.attr);
      default: return n.text().replace(/\s+/g, ' ').trim();
    }
  },
  take(${'$'}, root, f) {
    let got;
    for (const css of [f.css].concat((f.or || []).filter((x) => x))) {
      const nodes = T.pick(${'$'}, root, css);
      if (f.many) {
        got = [].concat(...nodes.toArray().map((node) => T.fix(T.one(${'$'}, node, f), f.fixes))).filter(T.filled);
        if (got.length) return got;
      } else {
        got = nodes.length ? T.fix(T.one(${'$'}, nodes.first(), f), f.fixes) : undefined;
        if (T.filled(got) && got !== 'UNKNOWN') return got;
      }
    }
    return got;
  },
  jtake(item, f, input) {
    const x = [f.css].concat((f.or || []).filter((y) => y)).map((path) => T.get(item, path)).find(T.filled);
    if (f.fields && f.fields.length) return (Array.isArray(x) ? x : T.filled(x) ? [x] : []).map((y) => T.row((g) => T.jtake(y, g, input), f.fields));
    if (f.many) return (Array.isArray(x) ? x : x === undefined || x === null ? [] : [x]).reduce((all, y) => all.concat(T.fix(y, f.fixes, item, input)), []);
    return T.fix(Array.isArray(x) ? x[0] : x, f.fixes, item, input);
  },
  row(read, fields) {
    const o = {};
    for (const f of fields) { const x = read(f); if (x !== undefined && x !== null && x !== '') o[f.name] = x; }
    return o;
  },
  list(${'$'}, css, fields, or) {
    let nodes = T.pick(${'$'}, null, css);
    for (const other of (or || []).filter((x) => x)) { if (nodes.length) break; nodes = T.pick(${'$'}, null, other); }
    return nodes.map((_, el) => T.row((f) => T.take(${'$'}, el, f), fields)).get();
  },
  prose(${'$'}, tries, drop) {
    for (const css of tries) {
      const box = T.pick(${'$'}, null, css).first();
      if (!box.length) continue;
      const html = (box.html() || '').replace(/<(script|style|noscript)[\s\S]*?<\/\1>/gi, '').replace(/<br\s*\/?>/gi, '\n').replace(/<\/(p|div|h[1-6]|li|blockquote|section|tr)>/gi, '\n\n</$1>');
      const page = cheerio.load('<div id="ts-text">' + html + '</div>');
      if (drop) page('#ts-text').find(drop).remove();
      const text = page('#ts-text').text().split(/\n+/).map((x) => x.replace(/\s+/g, ' ').trim()).filter((x) => x).join('\n\n');
      if (text) return text;
    }
    return '';
  },
  dig(html, kind, mark, path) {
    let text = String(html || '');
    if (kind === 'addresses') {
      text = text.replace(/\\u002[fF]/g, '/').replace(/\\+\//g, '/').replace(/\\u0026/g, '&').replace(/&amp;/g, '&');
      const seen = {};
      const found = text.match(/(?:https?:)?\/\/[^\s"'<>\\)]+/g) || [];
      // An address without the site in front only counts when it stands in quotes and a text to look for was given.
      const own = mark ? (text.match(/["']\/(?!\/)[^\s"'<>\\)]+/g) || []).map((x) => T.url(x.slice(1))) : [];
      return found.concat(own).filter((x) => (!mark || x.indexOf(mark) >= 0) && (!path || new RegExp(path).test(x)) && !seen[x] && (seen[x] = true));
    }
    const at = mark ? text.indexOf(mark) : 0;
    if (at < 0) return undefined;
    const found = T.json(text, at + mark.length);
    return T.get(found, path);
  },
  json(text, at) {
    const start = text.slice(at).search(/[\[{]/);
    if (start < 0) return undefined;
    at += start;
    let depth = 0, quote = '';
    for (let i = at; i < text.length; i++) {
      const c = text.charAt(i);
      if (quote) { if (c === '\\') i++; else if (c === quote) quote = ''; continue; }
      if (c === '"' || c === "'" || c === '`') quote = c;
      else if (c === '{' || c === '[') depth++;
      else if ((c === '}' || c === ']') && --depth === 0) {
        const part = text.slice(at, i + 1);
        try { return JSON.parse(part); } catch (e) { return T.loose(part); }
      }
    }
    return undefined;
  },
  loose(part) {
    const quoted = part.replace(/'((?:[^'\\]|\\.)*)'/g, (_, x) => JSON.stringify(x.replace(/\\'/g, "'"))).replace(/([{,]\s*)([A-Za-z_$][\w$]*)\s*:/g, '$1"$2":').replace(/,\s*([}\]])/g, '$1');
    try { return JSON.parse(quoted); } catch (e) { return undefined; }
  },
  async visit(list, s, fields, input) {
    if (!Array.isArray(list)) return list;
    const out = [];
    for (let i = 0; i < list.length; i += 4) {
      const part = await Promise.all(list.slice(i, i + 4).map(async (item, k) => {
        if (i + k >= s.limit) return item;
        try {
          const got = await T.fetch({ url: s.url, read: s.read }, input, item);
          return Object.assign({}, item, T.row((f) => (s.read === 'json' ? T.jtake(got, f) : T.take(got, null, f)), fields));
        } catch (e) { return item; }
      }));
      out.push(...part);
    }
    return out;
  },
  arrange(v, how, field) {
    if (!Array.isArray(v)) return v;
    const list = v.slice();
    if (how === 'reverse') return list.reverse();
    if (how === 'count') return list.map((x, i) => (x && typeof x === 'object' && !T.filled(x[field || 'number']) ? Object.assign({}, x, { [field || 'number']: list.length - i }) : x));
    const of = (x) => (field ? T.get(x, field) : x);
    if (how === 'az') return list.sort((a, b) => (String(of(a)) < String(of(b)) ? -1 : 1));
    const n = (x) => { const y = Number(of(x)); return isNaN(y) ? -Infinity : y; };
    return list.sort((a, b) => (how === 'high' ? n(b) - n(a) : n(a) - n(b)));
  },
  combine(kept, v, how, key) {
    if (how !== 'add') return Object.assign({}, kept, v);
    const all = (Array.isArray(kept) ? kept : []).concat(Array.isArray(v) ? v : []);
    return key ? T.keep(all, key, 'unique') : all;
  },
  test(v, ${'$'}, input, test, value) {
    if (test === 'query') return !!input.query;
    if (test === 'genre') return !input.query && !!(input.genre || (input.without && input.without.length));
    if (test === 'sort') return !input.query && !!input.sort;
    if (test === 'has') return !!${'$'} && ${'$'}(value).length > 0;
    if (typeof v === 'function') return test === 'contains' ? v.__html.indexOf(value) >= 0 : false;
    if (test === 'contains') return JSON.stringify(v === undefined ? null : v).indexOf(value) >= 0;
    return v === undefined || v === null || v === '' || (Array.isArray(v) ? v.length === 0 : typeof v === 'object' && Object.keys(v).length === 0);
  },
  unscramble(v, cols, rows, order) {
    const list = String(order).split(/[^0-9]+/).filter((x) => x).map(Number);
    if (list.length !== cols * rows) throw new Error('The order needs ' + cols * rows + ' numbers and has ' + list.length);
    return T.pages(v).map((x) => ({ url: typeof x === 'string' ? x : x.url, descramble: { cols, rows, order: list } }));
  },
  chapter(id, mangaId, v) {
    return typeof v === 'string' ? { id, mangaId, pages: [], text: v } : { id, mangaId, pages: T.pages(v) };
  },
  jlist(v, path, fields, input) { const a = T.get(v, path); return (Array.isArray(a) ? a : []).map((item) => T.row((f) => T.jtake(item, f, input), fields)); },
  fix(x, fixes, item, input) {
    for (const f of fixes || []) {
      if (x === undefined || x === null || typeof x === 'object' && !Array.isArray(x)) return x;
      const s = String(x);
      switch (f.kind) {
        case 'absolute': x = s ? T.url(s) : s; break;
        case 'path': { const full = T.url(s); const o = T.origin(); x = full.indexOf(o + '/') === 0 ? full.slice(o.length) : full === o ? '/' : full; break; }
        case 'number': { const m = s.match(/-?\d+(?:\.\d+)?/); x = m ? Number(m[0]) : undefined; break; }
        case 'chapter': x = T.number(s); break;
        case 'times': x = isNaN(Number(s)) ? undefined : Number(s) * Number(f.a || 1); break;
        case 'param': { const m = s.match(new RegExp('[?&]' + f.a + '=([^&#]*)')); x = m ? decodeURIComponent(m[1]) : undefined; break; }
        case 'decode': try { x = decodeURIComponent(s); } catch (e) {} break;
        case 'base64': x = App.base64Decode(s); break;
        case 'lower': x = s.toLowerCase(); break;
        case 'regex': { const m = s.match(new RegExp(f.a)); x = m ? (m[1] !== undefined ? m[1] : m[0]) : undefined; break; }
        case 'replace': x = s.split(f.a).join(f.b || ''); break;
        case 'after': { const i = s.indexOf(f.a); x = i >= 0 ? s.slice(i + f.a.length).trim() : s; break; }
        case 'split': x = s.split(f.a || ',').map((y) => y.trim()).filter((y) => y); break;
        case 'before': { const i = s.indexOf(f.a); x = i >= 0 ? s.slice(0, i).trim() : s; break; }
        case 'fill': x = f.a.replace(/\{([^}]*)\}/g, (_, path) => (!path ? s : path.charAt(0) === '@' ? T.fill('{' + path.slice(1) + '}', input || {}, item) : String(T.filled(T.get(item, path)) ? T.get(item, path) : ''))); break;
        case 'prefix': x = (f.a || '') + s; break;
        case 'date': x = T.time(s); break;
        case 'status': x = T.status(s); break;
        case 'count': x = T.count(s); break;
        case 'length': x = T.seconds(s); break;
        case 'age': x = T.age(s); break;
        case 'json': try { x = JSON.parse(s); } catch (e) { x = undefined; } break;
      }
    }
    return x;
  },
  step(i, x) {
    const t = globalThis.__tsTrace;
    if (t) t.push({ i, v: T.peek(x) });
    return x;
  },
  peek(x) {
    if (typeof x === 'function' && x.__html !== undefined) {
      return { page: { url: x.__url, status: x.__status, size: x.__html.length, title: x('title').first().text().trim(), html: x.__html.slice(0, 900000) } };
    }
    if (Array.isArray(x)) return { count: x.length, value: x.slice(0, 60) };
    return { value: x === undefined ? null : x };
  },
};
"""
