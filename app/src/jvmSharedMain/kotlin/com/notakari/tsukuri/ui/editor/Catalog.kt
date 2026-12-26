package com.notakari.tsukuri.ui.editor

import androidx.compose.ui.graphics.Color
import com.notakari.tsukuri.ui.Ink

// What a suggestion is, which decides its mark in the list.
enum class Kind(val mark: String, val color: Color) {
    Method("fn", Color(0xFF6EA8FE)),
    Field("pr", Color(0xFF5BD49A)),
    Snippet("sn", Color(0xFFF2C14E)),
    Keyword("kw", Color(0xFFC792EA)),
    Word("ab", Ink.Text3),
}

// One suggestion. A | in insert marks where the cursor goes.
data class Item(val label: String, val insert: String, val kind: Kind, val about: String = "")

// Everything the editor knows about the source format, cheerio, CryptoJS and plain JavaScript.
object Catalog {
    private fun m(label: String, insert: String, about: String) = Item(label, insert, Kind.Method, about)
    private fun f(label: String, about: String) = Item(label, label, Kind.Field, about)

    val app = listOf(
        m("createRequestManager", "createRequestManager({ rateLimit: { requestsPerSecond: |4 } })", "Makes the request manager. Keep one for the whole source."),
        m("createRequest", "createRequest({ url: |, method: 'GET' })", "A request for requests.schedule. Also takes headers and body."),
        m("getSourceSetting", "getSourceSetting('|')", "Reads a setting the user set for this source, as text, or undefined."),
        m("createSourceStateManager", "createSourceStateManager()", "Keeps values between runs: store(key, value) and retrieve(key)."),
        m("base64Encode", "base64Encode(|)", "Text to base64."),
        m("base64Decode", "base64Decode(|)", "Base64 to text."),
        m("requestBrowserVerification", "requestBrowserVerification({ url: | })", "Opens the site in the browser so a bot check can pass."),
        m("executeInWebView", "executeInWebView({ url: |, script: 'window.__reportResult(document.title)', timeoutMs: 30000 })", "Runs a script in a real page. Answers { value } or { error }."),
        m("descrambleImage", "descrambleImage(|)", "Not in Hashiri yet."),
    )

    val requests = listOf(m("schedule", "schedule(App.createRequest({ url: |, method: 'GET' }))", "Sends a request. Answers { status, data, headers }."))

    val response = listOf(f("status", "The HTTP status number."), f("data", "The body as text."), f("headers", "The answer headers."))

    val state = listOf(
        m("store", "store('|', value)", "Saves a value under a key."),
        m("retrieve", "retrieve('|')", "Reads a saved value. A promise."),
    )

    val cheerio = listOf(
        m("find", "find('|')", "Parts inside these that match a selector."),
        m("text", "text()", "The text of the parts, joined."),
        m("attr", "attr('|')", "An attribute of the first part, like href or src."),
        m("html", "html()", "The inner HTML of the first part."),
        m("first", "first()", "Only the first part."),
        m("last", "last()", "Only the last part."),
        m("eq", "eq(|)", "The part at a position, from 0."),
        m("map", "map((_, el) => |).get()", "Turns each part into a value. End with get() for an array."),
        m("each", "each((i, el) => {\n  |\n})", "Runs code for each part."),
        m("get", "get()", "The values as a plain array."),
        m("toArray", "toArray()", "The parts as a plain array."),
        m("filter", "filter('|')", "Keeps the parts that match."),
        m("not", "not('|')", "Drops the parts that match."),
        m("children", "children('|')", "Direct children, matching when a selector is given."),
        m("parent", "parent()", "The parent of each part."),
        m("closest", "closest('|')", "The nearest parent that matches."),
        m("next", "next()", "The next sibling."),
        m("prev", "prev()", "The sibling before."),
        m("siblings", "siblings('|')", "The other parts beside it."),
        m("is", "is('|')", "True when a part matches."),
        m("hasClass", "hasClass('|')", "True when a part has the class."),
        m("data", "data('|')", "A data- attribute."),
        m("contents", "contents()", "Children with text nodes."),
        m("remove", "remove()", "Takes the parts out of the page."),
        f("length", "How many parts."),
    )

    val crypto = listOf(
        m("MD5", "MD5(|).toString()", "MD5 hash."),
        m("SHA1", "SHA1(|).toString()", "SHA1 hash."),
        m("SHA256", "SHA256(|).toString()", "SHA256 hash."),
        m("HmacSHA256", "HmacSHA256(|, key).toString()", "HMAC with SHA256."),
        Item("AES.decrypt", "AES.decrypt(|, key).toString(CryptoJS.enc.Utf8)", Kind.Method, "AES decrypt to text."),
        Item("AES.encrypt", "AES.encrypt(|, key).toString()", Kind.Method, "AES encrypt."),
        Item("enc.Utf8.parse", "enc.Utf8.parse(|)", Kind.Method, "Text to a word array."),
        Item("enc.Base64.parse", "enc.Base64.parse(|)", Kind.Method, "Base64 to a word array."),
        Item("enc.Hex.parse", "enc.Hex.parse(|)", Kind.Method, "Hex to a word array."),
        f("enc", "Encoders: Utf8, Base64, Hex, Latin1."),
    )

    // Methods every text, array and promise has, offered after a dot when nothing better is known.
    val members = cheerio + listOf(
        m("trim", "trim()", "Text without spaces at the ends."),
        m("replace", "replace(/|/g, '')", "Replaces a match."),
        m("split", "split('|')", "Text into an array."),
        m("match", "match(/|/)", "The first match of a pattern."),
        m("includes", "includes(|)", "True when it holds the value."),
        m("startsWith", "startsWith('|')", "True when the text starts so."),
        m("endsWith", "endsWith('|')", "True when the text ends so."),
        m("toLowerCase", "toLowerCase()", "Small letters."),
        m("slice", "slice(|)", "A part of the text or array."),
        m("join", "join('|')", "An array into text."),
        m("push", "push(|)", "Adds to an array."),
        m("forEach", "forEach((item) => {\n  |\n})", "Runs code for each item."),
        m("reverse", "reverse()", "Turns the array around."),
        m("some", "some((item) => |)", "True when one item passes."),
        m("then", "then((value) => |)", "Runs after a promise."),
        m("padStart", "padStart(|, '0')", "Pads the text at the start."),
    )

    val globals = listOf(
        Item("App", "App.", Kind.Field, "The source format's helpers."),
        m("cheerio.load", "cheerio.load(|)", "Reads HTML. Gives back the \$ to select parts with."),
        Item("CryptoJS", "CryptoJS.", Kind.Field, "Hashes and AES."),
        m("console.log", "console.log(|)", "Writes to the console."),
        m("JSON.parse", "JSON.parse(|)", "Text to a value."),
        m("JSON.stringify", "JSON.stringify(|)", "A value to text."),
        m("encodeURIComponent", "encodeURIComponent(|)", "Makes text safe inside an address."),
        m("decodeURIComponent", "decodeURIComponent(|)", "Reverses encodeURIComponent."),
        m("parseInt", "parseInt(|, 10)", "Text to a whole number."),
        m("parseFloat", "parseFloat(|)", "Text to a number."),
        m("Number", "Number(|)", "Text to a number."),
        m("Promise.all", "Promise.all(|)", "Waits for many promises at once."),
        m("setTimeout", "setTimeout(() => |, 1000)", "Runs code later."),
        Item("module.exports", "module.exports = { Source };", Kind.Snippet, "The line a source ends with."),
    )

    val keywords = listOf(
        "const", "let", "var", "async", "await", "function", "return", "if", "else", "for", "of", "in", "while", "try", "catch",
        "finally", "throw", "new", "class", "extends", "this", "null", "undefined", "true", "false", "typeof", "break", "continue",
    ).map { Item(it, it, Kind.Keyword) }

    // Source methods as whole bodies, offered inside the class.
    val methods = listOf(
        Item("getSearchResults", "async getSearchResults(request, metadata) {\n  const pageNumber = (metadata && metadata.page) || 1;\n  const title = (request && request.title) || '';\n  |\n  return { results: [], metadata: undefined };\n}", Kind.Snippet, "Search and browse. Gives back { results, metadata }."),
        Item("getMangaDetails", "async getMangaDetails(mangaId) {\n  |\n  return { mangaInfo: { title: '', image: '', desc: '', status: 'UNKNOWN', tags: [] } };\n}", Kind.Snippet, "The title page. Gives back { mangaInfo }."),
        Item("getChapters", "async getChapters(mangaId) {\n  |\n  return [];\n}", Kind.Snippet, "The chapter list: { id, name, number, time }."),
        Item("getChapterDetails", "async getChapterDetails(mangaId, chapterId) {\n  |\n  return { id: chapterId, mangaId, pages: [] };\n}", Kind.Snippet, "The page pictures of a chapter."),
        Item("getSearchTags", "async getSearchTags() {\n  return [|];\n}", Kind.Snippet, "Genres and filters for search."),
        Item("getSourceFeeds", "getSourceFeeds() {\n  return [{ id: 'popular', name: 'Popular' }|];\n}", Kind.Snippet, "The rows on the source's home."),
        Item("getVideos", "async getVideos(mangaId, chapterId) {\n  |\n  return [];\n}", Kind.Snippet, "Video sources of an episode."),
        Item("getChapterDates", "async getChapterDates(mangaId) {\n  |\n  return {};\n}", Kind.Snippet, "Dates of chapters, when they load apart."),
        Item("page helper", "async function page(path) {\n  const response = await requests.schedule(App.createRequest({ url: full(path), method: 'GET' }));\n  if (response.status >= 400) throw new Error('HTTP ' + response.status + ' for ' + path);\n  return cheerio.load(response.data);\n}|", Kind.Snippet, "Loads a page and reads it with cheerio."),
        Item("try catch", "try {\n  |\n} catch (e) {\n  console.error(e);\n}", Kind.Snippet, "Catches an error."),
        Item("for of", "for (const item of |) {\n}", Kind.Snippet, "A loop over a list."),
    )

    // What to offer after a dot, by the word before it.
    fun after(owner: String): List<Item> = when (owner) {
        "App" -> app
        "requests" -> requests
        "response", "res", "resp" -> response + members
        "CryptoJS" -> crypto
        "state", "stateManager", "store" -> state
        "JSON" -> listOf(m("parse", "parse(|)", "Text to a value."), m("stringify", "stringify(|)", "A value to text."))
        "console" -> listOf("log", "warn", "error", "info").map { m(it, "$it(|)", "Writes to the console.") }
        else -> members
    }
}
