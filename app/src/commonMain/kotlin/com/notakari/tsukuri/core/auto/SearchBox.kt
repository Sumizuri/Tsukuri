package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Document
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// The search of a site as a person would use it: the page it is on, and what happens when a word is typed into the box.
class SearchBox(private val web: SiteWeb) {
    // The page with the full search or the whole list, when the front page links to one.
    suspend fun page(home: Document): SitePage? {
        val links = Links.of(home).filter { place.containsMatchIn(it.path) }.distinctBy { it.url }.sortedBy { l -> order.indexOfFirst { it in l.path.lowercase() } }
        return links.firstOrNull()?.let { web.tryPage(it.href) }
    }

    // Types the word into the box in the hidden browser and tells the addresses the site then goes to or asks, each with what it sends along.
    suspend fun typed(url: String, word: String): List<Pair<String, String>> {
        val text = web.ask(url, script.replace("WORD", JsonPrimitive(word).toString())) ?: return emptyList()
        val list = runCatching { Json.parseToJsonElement(text) }.getOrNull().let { if (it is JsonPrimitive) runCatching { Json.parseToJsonElement(it.content) }.getOrNull() else it } as? JsonArray
        return list.orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.map { it.substringBefore('\n') to it.substringAfter('\n', "") }.filter { it.first.startsWith("http") && Links.sameSite(it.first, url) }.distinct().take(4)
    }

    companion object {
        // True when there is a box to type in that no form sends anywhere.
        fun loose(page: Document): Boolean = page.select("input[type=search], input[type=text]").any { i -> i.closest("form") == null && Regex("(?i)search|query|filter|busca|recherche|cari|tìm|suche|cerca").containsMatchIn(i.attributes().joinToString(" ") { it.value }) }

        private val order = listOf("search", "filter", "browse", "director", "catalog", "explore")
        private val place = Regex("(?i)^(/[a-z]{2})?/(advanced[-_]?search|search|filter|browse|director(y|io)|catalog(ue|o)?|explore)/?$")

        private val script = """
            new Promise(function (done) {
              var word = WORD, over = false;
              function has(u) { try { u = decodeURIComponent(String(u).replace(/\+/g, ' ')); } catch (e) {} return u.toLowerCase().indexOf(word.toLowerCase()) >= 0; }
              function end(list) { if (!over) { over = true; done(JSON.stringify(list)); } }
              // What the page sends by itself, and what it loads once the box is used.
              var sent = [], known = {};
              function note(method, u, body) {
                try { u = new URL(u, location.href).href; } catch (x) { return; }
                body = typeof body === 'string' ? body : body instanceof URLSearchParams ? body.toString() : '';
                if (/post/i.test(method || '') && has(body) && body.length < 1500) sent.push(u + '\n' + body);
              }
              var ask = window.fetch, go = XMLHttpRequest.prototype.open, send = XMLHttpRequest.prototype.send;
              window.fetch = function (u, o) { note(o && o.method, u && u.url || u, o && o.body); return ask.apply(this, arguments); };
              XMLHttpRequest.prototype.open = function (m, u) { this.tsAsk = [m, u]; return go.apply(this, arguments); };
              XMLHttpRequest.prototype.send = function (b) { if (this.tsAsk) note(this.tsAsk[0], this.tsAsk[1], b); return send.apply(this, arguments); };
              function data() { return performance.getEntriesByType('resource').filter(function (r) { return /fetch|xmlhttp/.test(r.initiatorType) && !/cdn-cgi|analytics|\/event/.test(r.name); }).map(function (r) { return r.name; }); }
              data().forEach(function (u) { known[u] = true; });
              function fresh() { return data().filter(function (u) { return !known[u]; }).slice(0, 2); }
              function calls() { return performance.getEntriesByType('resource').map(function (r) { return r.name; }).filter(function (u) { return has(u) && !/\.(jpe?g|png|webp|gif|css|js)(\?|$)/i.test(u); }); }
              if (window.navigation && navigation.addEventListener) navigation.addEventListener('navigate', function (e) {
                if (!has(e.destination.url)) return;
                try { e.preventDefault(); } catch (x) {}
                end([e.destination.url]);
              });
              function box() {
                var all = [].slice.call(document.querySelectorAll('input')).filter(function (i) {
                  if (!/^(text|search|)$/.test(i.getAttribute('type') || '')) return false;
                  if (i.form && i.form.querySelector('input[type=password], input[type=email]')) return false;
                  var says = [i.type, i.name, i.id, i.className, i.placeholder, i.getAttribute('aria-label'), i.form && i.form.className, i.getAttribute('wire:model')].join(' ');
                  return /search|query|keyword|busca|recherche|cari|t[i\u00ec]m|suche|cerca|\u043f\u043e\u0438\u0441\u043a|\u641c/i.test(says);
                });
                return all.filter(function (i) { return i.offsetParent; })[0] || all[0];
              }
              function type(i) {
                i.focus();
                var set = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
                set.call(i, word);
                i.dispatchEvent(new Event('input', { bubbles: true }));
                i.dispatchEvent(new Event('change', { bubbles: true }));
                ['keydown', 'keypress', 'keyup'].forEach(function (k) { i.dispatchEvent(new KeyboardEvent(k, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true })); });
                setTimeout(function () {
                  if (over) return;
                  var near = i.form || i.parentElement && i.parentElement.parentElement || document;
                  var b = near.querySelector('button[type=submit], input[type=submit], [class*=search][class*=btn], button, a[class*=search]');
                  if (i.form && i.form.requestSubmit && i.form.getAttribute('method') !== 'dialog') { try { i.form.requestSubmit(); } catch (x) {} }
                  if (!over && b) b.click();
                }, 1200);
              }
              var i = box();
              if (!i || !i.offsetParent) {
                var open = document.querySelector('[class*=search][class*=btn], [class*=btn][class*=search], button[aria-label*=earch], a[class*=search], [id*=search] button, [class*=search] button');
                if (open) try { open.click(); } catch (x) {}
              }
              setTimeout(function () { var now = box() || i; if (now) type(now); else end([]); }, i && i.offsetParent ? 0 : 700);
              setTimeout(function () { end((has(location.href) ? [location.href] : []).concat(calls(), sent, fresh())); }, 6000);
            })
        """.trimIndent()
    }
}
