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
  feed(id) { const f = FEEDS.find((x) => x.id === id) || FEEDS[0] || { id: '' }; return f.path || f.id; },
  get(x, path) {
    if (!path) return x;
    return String(path).split('.').reduce((o, k) => (o === undefined || o === null ? undefined : o[k]), x);
  },
  fill(text, input, v) {
    return String(text || '').replace(/\{(\w+)(?:\.([\w.]+))?\}/g, (all, key, path) => {
      if (key === 'base') return BASE;
      if (key === 'query') return encodeURIComponent(input.query || '');
      const x = key === 'value' ? T.get(v, path) : input[key];
      return x === undefined || x === null ? '' : String(x);
    });
  },
  async load(url, o) {
    const key = (o.post ? 'POST ' : 'GET ') + url + (o.body ? ' ' + o.body : '') + (o.browser ? ' browser' : '');
    const cache = globalThis.__tsCache;
    if (cache && cache[key]) return cache[key];
    let got;
    if (o.browser) {
      const script = '(function w(n){var s=' + JSON.stringify(o.wait || '') + ';if(!s||document.querySelector(s)||n>60){window.__reportResult(document.documentElement.outerHTML)}else{setTimeout(function(){w(n+1)},250)}})(0)';
      const answer = await App.executeInWebView({ url, script, timeoutMs: 30000 });
      if (answer && answer.error) throw new Error('The browser could not open ' + url + ': ' + answer.error);
      const html = answer ? answer.value : null;
      got = { status: 200, data: typeof html === 'string' ? html : JSON.stringify(html) };
    } else {
      const headers = o.post ? { 'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest' } : {};
      const response = await requests.schedule(App.createRequest({ url, method: o.post ? 'POST' : 'GET', headers, body: o.post ? o.body : undefined }));
      got = { status: response.status, data: response.data };
    }
    if (got.status >= 400) throw new Error('HTTP ' + got.status + ' for ' + url);
    if (cache) { globalThis.__tsFresh = globalThis.__tsFresh || {}; globalThis.__tsFresh[key] = got; }
    return got;
  },
  async fetch(s, input, v) {
    const url = T.url(T.fill(s.empty && !input.query ? s.empty : s.url, input, v));
    const got = await T.load(url, { post: s.post, body: s.body ? T.fill(s.body, input, v) : '', browser: s.browser, wait: s.wait });
    const data = typeof got.data === 'string' ? got.data : JSON.stringify(got.data);
    if (s.read === 'json') return JSON.parse(data);
    if (s.read === 'text') return data;
    const ${'$'} = cheerio.load(data);
    ${'$'}.__url = url; ${'$'}.__status = got.status; ${'$'}.__html = data;
    return ${'$'};
  },
  pick(${'$'}, root, css) {
    if (!css) return root ? ${'$'}(root) : ${'$'}.root();
    return root ? ${'$'}(root).find(css) : ${'$'}(css);
  },
  one(${'$'}, node, f) {
    const n = ${'$'}(node);
    switch (f.take) {
      case 'own': return n.contents().filter((_, c) => c.type === 'text').text().replace(/\s+/g, ' ').trim();
      case 'html': return (n.html() || '').trim();
      case 'link': return n.attr('href') || n.find('a').first().attr('href');
      case 'image': {
        const img = n.is('img') ? n : n.find('img').first();
        return img.attr('data-src') || img.attr('data-lazy-src') || img.attr('data-original') || (img.attr('srcset') || '').trim().split(/\s+/)[0] || img.attr('src');
      }
      case 'attr': return n.attr(f.attr);
      default: return n.text().replace(/\s+/g, ' ').trim();
    }
  },
  take(${'$'}, root, f) {
    const nodes = T.pick(${'$'}, root, f.css);
    if (f.many) return nodes.map((_, node) => T.fix(T.one(${'$'}, node, f), f.fixes)).get().filter((x) => x !== undefined && x !== null && x !== '');
    return nodes.length ? T.fix(T.one(${'$'}, nodes.first(), f), f.fixes) : undefined;
  },
  jtake(item, f) {
    const x = T.get(item, f.css);
    if (f.many) return (Array.isArray(x) ? x : x === undefined || x === null ? [] : [x]).map((y) => T.fix(y, f.fixes));
    return T.fix(x, f.fixes);
  },
  row(read, fields) {
    const o = {};
    for (const f of fields) { const x = read(f); if (x !== undefined && x !== null && x !== '') o[f.name] = x; }
    return o;
  },
  list(${'$'}, css, fields) { return T.pick(${'$'}, null, css).map((_, el) => T.row((f) => T.take(${'$'}, el, f), fields)).get(); },
  jlist(v, path, fields) { const a = T.get(v, path); return (Array.isArray(a) ? a : []).map((item) => T.row((f) => T.jtake(item, f), fields)); },
  fix(x, fixes) {
    for (const f of fixes || []) {
      if (x === undefined || x === null) return x;
      const s = String(x);
      switch (f.kind) {
        case 'absolute': x = s ? T.url(s) : s; break;
        case 'path': { const full = T.url(s); const o = T.origin(); x = full.indexOf(o + '/') === 0 ? full.slice(o.length) : full === o ? '/' : full; break; }
        case 'number': { const m = s.match(/-?\d+(?:\.\d+)?/); x = m ? Number(m[0]) : undefined; break; }
        case 'regex': { const m = s.match(new RegExp(f.a)); x = m ? (m[1] !== undefined ? m[1] : m[0]) : undefined; break; }
        case 'replace': x = s.split(f.a).join(f.b || ''); break;
        case 'after': { const i = s.indexOf(f.a); x = i >= 0 ? s.slice(i + f.a.length).trim() : s; break; }
        case 'before': { const i = s.indexOf(f.a); x = i >= 0 ? s.slice(0, i).trim() : s; break; }
        case 'prefix': x = (f.a || '') + s; break;
        case 'date': x = T.time(s); break;
        case 'status': x = T.status(s); break;
        case 'json': try { x = JSON.parse(s); } catch (e) { x = undefined; } break;
      }
    }
    return x;
  },
  time(s) {
    const t = s.toLowerCase();
    const m = t.match(/(\d+)\s*(second|sec|minute|min|hour|hr|day|week|month|year)s?\s*ago/);
    const units = { second: 1e3, sec: 1e3, minute: 6e4, min: 6e4, hour: 36e5, hr: 36e5, day: 864e5, week: 6048e5, month: 2592e6, year: 31536e6 };
    if (m) return Date.now() - Number(m[1]) * units[m[2]];
    if (/today|just now|hour|minute/.test(t)) return Date.now();
    if (/yesterday/.test(t)) return Date.now() - 864e5;
    const d = Date.parse(s);
    return isNaN(d) ? undefined : d;
  },
  status(s) {
    const t = s.toLowerCase();
    if (/ongoing|publishing|releasing|updating|on going/.test(t)) return 'ONGOING';
    if (/complete|finished|ended/.test(t)) return 'COMPLETED';
    if (/hiatus|paused|on hold/.test(t)) return 'HIATUS';
    if (/cancel|dropped|discontinued/.test(t)) return 'CANCELLED';
    return 'UNKNOWN';
  },
  keep(list, field, test, value) {
    if (!Array.isArray(list)) return list;
    const of = (x) => (field ? T.get(x, field) : x);
    if (test === 'unique') { const seen = {}; return list.filter((x) => { const k = String(of(x)); if (seen[k]) return false; seen[k] = true; return true; }); }
    return list.filter((x) => {
      const s = of(x) === undefined || of(x) === null ? '' : String(of(x));
      if (test === 'contains') return s.indexOf(value) >= 0;
      if (test === 'not') return s.indexOf(value) < 0;
      if (test === 'matches') return new RegExp(value).test(s);
      return s !== '';
    });
  },
  results(v) {
    return (Array.isArray(v) ? v : []).filter((x) => x && x.mangaId).map((x) => Object.assign({}, x, x.image ? { image: T.url(String(x.image)) } : {}, { mangaId: String(x.mangaId) }));
  },
  chapters(v) {
    const seen = {};
    return (Array.isArray(v) ? v : []).filter((x) => x && x.id !== undefined && x.id !== null).map((x) => Object.assign({}, x, { id: String(x.id) })).filter((x) => (seen[x.id] ? false : (seen[x.id] = true)));
  },
  pages(v) {
    return (Array.isArray(v) ? v : []).map((x) => (x && typeof x === 'object' ? x.url || x.image || x.value || Object.values(x)[0] : x)).filter((x) => x).map((x) => T.url(String(x)));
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
