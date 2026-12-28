package com.notakari.tsukuri.core.blocks

// The second half of the helpers: what turns the texts of a site into the fields the apps read.
internal const val FieldHelpersJs: String = """
Object.assign(T, {
  number(s) {
    const m = s.match(/(?:chapters?|chap|ch|episodes?|ep|cap[ií]tulo|cap|chapitre|kapitel|глава|chương|bab)[\s._:#\/-]*(\d+(?:[.-]\d{1,2}(?!\d))?)/i) || s.match(/第\s*(\d+(?:\.\d+)?)/) || s.match(/#\s*(\d+(?:\.\d+)?)/);
    if (m) return Number(m[1].replace('-', '.'));
    const all = s.replace(/\b(?:vol(?:ume)?|season|s)[\s.]*\d+/gi, ' ').match(/\d+(?:\.\d+)?/g);
    return all ? Number(all[0]) : undefined;
  },
  time(s) {
    s = s.trim();
    if (/^\d{10}$/.test(s)) return Number(s) * 1000;
    if (/^\d{13}$/.test(s)) return Number(s);
    const t = s.toLowerCase();
    const m = t.match(/(\d+|\ban?)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?|days?|weeks?|months?|years?|mo|[smhdwy])\b(?:\s*ago)?/);
    const units = { s: 1e3, m: 6e4, h: 36e5, d: 864e5, w: 6048e5, mo: 2592e6, y: 31536e6 };
    if (m && (/ago/.test(t) || /^(\d+|an?)\s*[a-z]+$/.test(t))) {
      const unit = /^mo/.test(m[2]) ? 'mo' : m[2].charAt(0);
      return Date.now() - (Number(m[1]) || 1) * units[unit];
    }
    const said = [['mo', 'mes(?:es)?|m[eê]s|mois|bulan|ay|tháng|месяц[а-я]*|ヶ月|か月|个月'], ['s', 'segundos?|secondes?|detik|saniye|giây|секунд[а-я]*|秒'], ['m', 'minutos?|minutes?|menit|dakika|phút|минут[а-я]*|分'], ['h', 'horas?|heures?|jam|saat|giờ|час[а-я]*|時間|小时'], ['d', 'd[ií]as?|jours?|hari|gün|ngày|дн[а-я]*|день|日|天'], ['w', 'semanas?|semaines?|minggu|hafta|tuần|недел[а-я]*|週間|周'], ['y', 'a[ñn]os?|ans?|tahun|yıl|năm|лет|год[а-я]*|年']];
    if (/(^|\s)(hace|h[aá]|il y a|lalu|önce|trước|назад)(\s|$)|前/.test(t)) for (const [unit, name] of said) {
      const r = t.match(new RegExp('(\\d+|una?|um|une)\\s*(?:' + name + ')(?![a-zà-ÿа-я])'));
      if (r) return Date.now() - (Number(r[1]) || 1) * units[unit];
    }
    if (/today|just now|\bnew\b|\bhoy\b|\bhoje\b|aujourd|hari ini|bugün|hôm nay|сегодня/.test(t)) return Date.now();
    if (/yesterday|\bayer\b|\bontem\b|\bhier\b|kemarin|\bdün\b|hôm qua|вчера/.test(t)) return Date.now() - 864e5;
    const names = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec'];
    const w = t.match(/\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})/);
    if (w) return Date.UTC(Number(w[3]), names.indexOf(w[1]), Number(w[2]));
    const e = t.match(/\b(\d{1,2})(?:st|nd|rd|th)?[\s-]+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?,?[\s-]+(\d{4})/);
    if (e) return Date.UTC(Number(e[3]), names.indexOf(e[2]), Number(e[1]));
    // Months in other languages, by how they begin.
    const others = ['ene|janv?|oca|янв', 'f[eé][bv]|şub|фев', 'mar|мар', 'a[bv]r|nis|апр', 'ma[iy]|mei|ма[йя]', 'juin|haz|июн', 'juil|tem|июл', 'ago|ao[uû]|agu|ağu|авг', 'set|eyl|сен', 'out|okt|eki|окт', 'kas|ноя', 'di[cz]|dez|d[eé]c|des|ara|дек'];
    const f = t.match(/(\d{1,2})\s*(?:de\s+)?([^\d\s.,]{3,12})\.?,?\s*(?:de\s+)?(\d{4})/), g = f ? null : t.match(/([^\d\s.,]{3,12})\.?\s+(\d{1,2}),?\s+(\d{4})/);
    const month = f || g ? others.findIndex((x) => new RegExp('^(?:' + x + ')').test(f ? f[2] : g[1])) : -1;
    if (month >= 0) return Date.UTC(Number((f || g)[3]), month, Number(f ? f[1] : g[2]));
    const c = t.match(/(\d{4})\s*[年.]\s*(\d{1,2})\s*[月.]\s*(\d{1,2})/);
    if (c) return Date.UTC(Number(c[1]), Number(c[2]) - 1, Number(c[3]));
    const o = t.match(/^(\d{1,2})[\/.-](\d{1,2})[\/.-](\d{4})/);
    if (o) { const a = Number(o[1]), b = Number(o[2]); const day = a > 12 || t.indexOf('/') < 0 ? a : b; return Date.UTC(Number(o[3]), (day === a ? b : a) - 1, day); }
    const d = Date.parse(s);
    return isNaN(d) ? undefined : d;
  },
  status(s) {
    const t = s.toLowerCase();
    if (/ongoing|publishing|releasing|updating|on going|en (curso|emisi|cours)|em (andamento|lan)|berjalan|devam ediyor|in corso|laufend|đang|онгоинг|продолжается|连载|連載|مستمر/.test(t)) return 'ONGOING';
    if (/complet|finished|ended|finaliz|conclu|termin|tamat|selesai|tamamland|abgeschlossen|hoàn thành|завершен|完结|完結|مكتمل/.test(t)) return 'COMPLETED';
    if (/hiatus|paus|on hold|休/.test(t)) return 'HIATUS';
    if (/cancel|dropped|discontinued/.test(t)) return 'CANCELLED';
    return 'UNKNOWN';
  },
  count(s) {
    const m = s.replace(/(\d)[,\s](?=\d{3}\b)/g, '$1').match(/(\d+(?:[.,]\d+)?)\s*([kmb])?/i);
    return m ? Math.round(Number(m[1].replace(',', '.')) * ({ k: 1e3, m: 1e6, b: 1e9 }[(m[2] || '').toLowerCase()] || 1) * 100) / 100 : undefined;
  },
  seconds(s) {
    const c = s.match(/(?:(\d+):)?(\d{1,2}):(\d{2})/);
    if (c) return Number(c[1] || 0) * 3600 + Number(c[2]) * 60 + Number(c[3]);
    const h = s.match(/(\d+)\s*h/i), m = s.match(/(\d+)\s*m/i), n = s.match(/^\s*(\d+)\s*(?:s|sec|seconds)?\s*$/i);
    return h || m ? Number(h ? h[1] : 0) * 3600 + Number(m ? m[1] : 0) * 60 : n ? Number(n[1]) : undefined;
  },
  // The youngest age the words of a site mean, or nothing when they do not say.
  age(s) {
    const t = String(s).toLowerCase();
    if (/\b18\b|\badults?\b|hentai|erotic|porn|nsfw|\bsmut\b|explicit|\br-?18|^true$/.test(t)) return 18;
    if (/\b1[67]\b|mature|suggestive|\becchi\b/.test(t)) return 16;
    return /safe|everyone|all ages|^false$/.test(t) ? 0 : undefined;
  },
  cover(u) {
    const full = T.url(u);
    return typeof BIG === 'string' && App.getSourceSetting && App.getSourceSetting('coverQuality') === 'high' ? full.replace(new RegExp(BIG), '') : full;
  },
  // A title with every field in the form the apps read, and what follows from the others filled in.
  title(x, id) {
    const o = Object.assign({}, x);
    const list = (y) => (Array.isArray(y) ? y : T.filled(y) ? [y] : []);
    if (T.filled(o.image)) o.image = T.cover(o.image);
    if (T.filled(o.banner)) o.banner = T.url(o.banner);
    ['rating', 'views', 'chapters', 'ageRating'].forEach((k) => { if (o[k] !== undefined && typeof o[k] !== 'number') { const n = T.count(String(o[k])); if (n === undefined) delete o[k]; else o[k] = n; } });
    ['year', 'releaseDate', 'publisher', 'author', 'artist'].forEach((k) => { if (o[k] !== undefined) o[k] = list(o[k]).join(', '); });
    if (o.artist && o.author && o.author.toLowerCase().indexOf(o.artist.toLowerCase()) < 0) o.author += ', ' + o.artist;
    if (o.artist && !o.author) o.author = o.artist;
    if (o.status === 'COMPLETED' && o.completed === undefined) o.completed = true;
    if (o.ageRating === undefined && Array.isArray(o.tags)) { const n = T.age(o.tags.join(' ')); if (n) o.ageRating = n; }
    if (id && !o.webURL && /^(\/|https?:)/.test(id)) o.webURL = T.url(id);
    if (o.altTitles !== undefined) o.altTitles = list(o.altTitles).filter((y) => T.filled(y) && y !== o.title);
    if (Array.isArray(o.related)) o.related = T.results(o.related).filter((y) => y.mangaId !== id).slice(0, 30);
    if (Array.isArray(o.cast)) o.cast = o.cast.filter((y) => y && y.name).map((y) => Object.assign({}, y, y.image ? { image: T.url(y.image) } : {})).slice(0, 40);
    return o;
  },
  options(v) {
    const seen = {};
    return (Array.isArray(v) ? v : []).map((x) => (x && typeof x === 'object' ? { id: T.filled(x.id) ? x.id : x.label, label: T.filled(x.label) ? x.label : x.id } : { id: x, label: x }))
      .filter((x) => T.filled(x.id) && !seen[x.id] && (seen[x.id] = true)).map((x) => ({ id: String(x.id), label: String(x.label).trim() }));
  },
  // Small letters without accents, so a search finds a name however it is written.
  bare(x) { return String(x || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^\p{L}\p{N}]+/gu, ' ').trim(); },
  keep(list, field, test, value, input) {
    if (!Array.isArray(list)) return list;
    if (test === 'search') {
      const words = T.bare(input && input.query).split(' ').filter((w) => w);
      return list.filter((x) => { const s = T.bare(field ? T.get(x, field) : x); return words.every((w) => s.indexOf(w) >= 0); });
    }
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
    return (Array.isArray(v) ? v : []).filter((x) => x && x.mangaId).map((x) => Object.assign(T.title(x), { mangaId: String(x.mangaId) }));
  },
  // A chapter with every field in the form the apps read. A lock is told by a flag, and by the end of the name for apps that read that.
  part(x) {
    const o = Object.assign({}, x, { id: String(x.id) });
    ['name', 'volume', 'group', 'language', 'season', 'seasonName'].forEach((k) => { if (o[k] !== undefined) o[k] = Array.isArray(o[k]) ? o[k].join(', ') : String(o[k]); });
    ['number', 'duration'].forEach((k) => { if (typeof o[k] === 'string') { const n = Number(o[k]); if (isNaN(n)) delete o[k]; else o[k] = n; } });
    ['thumbnail', 'seasonCover'].forEach((k) => { if (o[k]) o[k] = T.url(o[k]); });
    const free = Number(o.unlockAt) || 0;
    const locked = free ? free > Date.now() : T.filled(o.locked) && !/^(false|0)$/.test(String(o.locked));
    delete o.locked;
    if (!locked) { delete o.unlockAt; return o; }
    o.isLocked = true;
    const minutes = Math.max(0, Math.round((free - Date.now()) / 6e4)), h = Math.floor(minutes / 60);
    if (!/\(locked/i.test(o.name || '')) o.name = (o.name || 'Chapter ' + (o.number || '')).trim() + (free ? ' (Locked, unlocks in ' + ([h ? h + 'h' : '', minutes % 60 ? (minutes % 60) + 'm' : ''].filter((y) => y).join(' ') || 'moments') + ')' : ' (Locked)');
    return o;
  },
  chapters(v) {
    const seen = {};
    return (Array.isArray(v) ? v : []).filter((x) => x && x.id !== undefined && x.id !== null).map(T.part).filter((x) => (seen[x.id] ? false : (seen[x.id] = true)));
  },
  pages(v) {
    return (Array.isArray(v) ? v : []).map((x) => (x && x.descramble ? x : x && typeof x === 'object' ? x.url || x.image || x.value || Object.values(x)[0] : x)).filter((x) => x).map((x) => (x.descramble ? x : T.url(String(x))));
  },
});
"""
