package com.notakari.tsukuri.core.auto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// One request a page made by itself, with what it sent along when it was a POST.
class Call(val url: String, val body: String?)

// What a page did while it was open: its requests, and where its button for reading leads.
class Opening(val calls: List<Call>, val go: String)

// Opens a page as a person would: waits, presses what shows more, scrolls down, and writes down every request on the way.
class Calls(private val web: SiteWeb) {
    // A busy computer can cut the first look short, so a page that seemed to ask for nothing is opened once more.
    suspend fun of(url: String): Opening? = look(url)?.takeIf { it.calls.isNotEmpty() || it.go.isNotEmpty() } ?: look(url)

    private suspend fun look(url: String): Opening? {
        val text = web.ask(url, script, early = true) ?: return null
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull().let { if (it is JsonPrimitive) runCatching { Json.parseToJsonElement(it.content) }.getOrNull() else it } as? JsonObject ?: return null
        val read = { o: JsonObject, key: String -> (o[key] as? JsonPrimitive)?.contentOrNull }
        val calls = (root["calls"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o -> read(o, "u")?.let { Call(it, read(o, "b")) } }
            .filter { Links.sameSite(it.url, url) && !noise.containsMatchIn(it.url) }.distinctBy { it.url + it.body }
        return Opening(calls, read(root, "go").orEmpty().takeIf { Links.sameSite(it, url) }.orEmpty())
    }

    companion object {
        private val noise = Regex("(?i)\\.(js|mjs|css|png|jpe?g|webp|avif|gif|svg|ico|woff2?|ttf|webmanifest)(\\?|$)|analytics|/cdn-cgi/|recaptcha|/ads?[/?]|comment|/view(s)?$|reaction|notif|/similar|/related|announce")

        private val script = """
            (function () {
              var log = [], go = '', last = Date.now(), over = false;
              function note(m, u, b) {
                last = Date.now();
                try { u = new URL(u, location.href).href; } catch (x) { return; }
                if (b instanceof URLSearchParams) b = b.toString();
                if (b instanceof FormData) { try { b = new URLSearchParams(b).toString(); } catch (x) { b = null; } }
                var post = /post/i.test(m || '');
                if (post && b && typeof b !== 'string') return;
                log.push(post ? { u: u, b: b || '' } : { u: u });
              }
              var ask = window.fetch, open = XMLHttpRequest.prototype.open, send = XMLHttpRequest.prototype.send;
              window.fetch = function (u, o) { note((o && o.method) || (u && u.method), (u && u.url) || u, o && o.body); return ask.apply(this, arguments); };
              XMLHttpRequest.prototype.open = function (m, u) { this.tsAsk = [m, u]; return open.apply(this, arguments); };
              XMLHttpRequest.prototype.send = function (b) { if (this.tsAsk) note(this.tsAsk[0], this.tsAsk[1], b); return send.apply(this, arguments); };
              var pressing = false;
              if (window.navigation && navigation.addEventListener) navigation.addEventListener('navigate', function (e) {
                if (!pressing) return;
                var to = e.destination.url;
                if (to.split('#')[0] === location.href.split('#')[0]) return;
                try { e.preventDefault(); } catch (x) {}
                if (!go) go = to;
              });
              function says(e) { return ((e.getAttribute('aria-label') || '') + ' ' + (e.textContent || '')).replace(/\s+/g, ' ').trim(); }
              function shown(e) { return e.offsetParent !== null && !e.closest('header, footer, nav, aside'); }
              function press(e) { pressing = true; e = e.querySelector('a, button') || e; try { e.click(); } catch (x) {} setTimeout(function () { pressing = false; }, 900); }
              function all(css) { return [].slice.call(document.querySelectorAll(css)).filter(shown); }
              function more() {
                var here = location.href.split(/[?#]/)[0];
                var stays = function (e) { var h = e.closest('a[href]'); return !h || /^(#|javascript:)/.test(h.getAttribute('href')) || h.href.split(/[?#]/)[0] === here; };
                var tabs = all('a, button, li, [role=tab]').filter(function (e) { return says(e).length < 40 && stays(e) && /^\W*(chapters?|episodes?|(chapters?|episodes?)\s*(list|index)|(all|full)\s*(chapters?|episodes?)|cap[i\u00ed]tulos?|epis[o\u00f3]dios?|chapitres?|kapitel|daftar chapter|table of contents|toc)(\s*\(?\d+\)?)?\W*$/i.test(says(e)); });
                var open = all('a, button, span, div[onclick], li').filter(function (e) { return says(e).length < 40 && stays(e) && /(show|load|view|see)\s*(all|more)|all chapters|(mostrar|ver|cargar|carregar)\s*(todos?|m[a\u00e1]s|mais)|(voir|afficher|charger)\s*(tout|plus)|mehr|tampilkan|xem th[e\u00ea]m/i.test(says(e)); });
                var pages = all('a, button, li').filter(function (e) { return stays(e) && /^(2|next|\u203a|\u00bb|>|siguiente|suivant)$/i.test(says(e)); });
                [tabs[0], open[0], open[1], pages[0]].forEach(function (e, i) { if (e) setTimeout(function () { press(e); }, i * 350); });
                setTimeout(function () { var l = all('a[href*=chap], a[href*=episod], a[href*=cap]'); if (l.length) l[l.length - 1].scrollIntoView(); window.scrollTo(0, document.body.scrollHeight); }, 1300);
              }
              function start() {
                var b = all('button, [role=button], div[onclick], li[onclick], a:not([href])').filter(function (e) { return says(e).length < 60 && /(chapter|cap[i\u00ed]tulo|chapitre|episode|epis[o\u00f3]dio|kapitel|ch\.|cap\.)\s*\d|(start|begin|read first|leer|empezar|lire)/i.test(says(e)); })[0];
                if (b) press(b);
              }
              function end() { if (over) return; over = true; window.__reportResult({ calls: log, go: go }); }
              function calm(quiet, most, then) { var at = Date.now(); (function look() { if (Date.now() - last > quiet && Date.now() - at > quiet || Date.now() - at > most) then(); else setTimeout(look, 150); })(); }
              function run() { calm(1200, 7000, function () { more(); setTimeout(function () { calm(900, 4000, function () { start(); setTimeout(end, 1000); }); }, 1500); }); }
              if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', run); else run();
              setTimeout(end, 19000);
            })();
        """.trimIndent()
    }
}
