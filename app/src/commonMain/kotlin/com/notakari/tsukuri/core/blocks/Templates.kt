package com.notakari.tsukuri.core.blocks

// Ready chains of blocks for kinds of sites that many sources share.
object Templates {
    class Template(val id: String, val title: String, val about: String, val make: (String) -> BlockSource)

    val all: List<Template> = listOf(
        Template("plain", "Plain site", "Empty selectors to fill by picking parts of the site.", ::plain),
        Template("madara", "Madara (WordPress)", "Sites on the Madara theme: .c-tabs-item, ajax chapters.", ::madara),
        Template("themesia", "MangaThemesia (WordPress)", "Sites on the MangaThemesia theme: .bsx cards, ts_reader pages.", ::themesia),
        Template("json", "JSON API", "A site that answers with JSON. Fill the paths.", ::json),
    )

    // Guesses the template from the html of the home page.
    fun detect(html: String): String = when {
        "wp-manga" in html || "madara" in html.lowercase() || "c-tabs-item__content" in html -> "madara"
        "ts_reader" in html || "mangareader" in html.lowercase() && "bsx" in html || "class=\"bsx\"" in html -> "themesia"
        else -> "plain"
    }

    private fun f(name: String, css: String = "", take: String = "text", vararg fixes: Fix, many: Boolean = false, attr: String = "") =
        FieldRead(name, css, take, attr, many, fixes.toList())

    private val path = Fix("path")
    private val absolute = Fix("absolute")

    fun plain(base: String) = BlockSource(
        base = base,
        feeds = listOf(Feed("recent", "Latest")),
        search = listOf(
            Fetch(url = "{base}/search?q={query}&page={page}", emptyUrl = "{base}/?page={page}"),
            MakeList(css = "", fields = listOf(f("mangaId", "a", "link", path), f("title", "a"), f("image", "img", "image", absolute))),
        ),
        details = listOf(
            Fetch(url = "{id}"),
            MakeObject(fields = listOf(f("title", "h1"))),
        ),
        chapters = listOf(
            Fetch(url = "{id}"),
            MakeList(css = "", fields = listOf(f("id", "", "link", path), f("name", ""), f("number", "", "text", Fix("number")))),
        ),
        pages = listOf(Fetch(url = "{chapter}")),
    )

    fun madara(base: String) = BlockSource(
        base = base,
        feeds = listOf(Feed("latest", "Latest", "latest"), Feed("trending", "Trending", "trending"), Feed("views", "Most views", "views")),
        search = listOf(
            Fetch(url = "{base}/page/{page}/?s={query}&post_type=wp-manga", emptyUrl = "{base}/page/{page}/?s=&post_type=wp-manga&m_orderby={feed}", next = ".nav-previous, a.nextpostslink, .wp-pagenavi a.next"),
            MakeList(
                css = ".c-tabs-item__content, .page-item-detail",
                fields = listOf(
                    f("mangaId", ".post-title a, h3 a", "link", path),
                    f("title", ".post-title a, h3 a"),
                    f("image", "img", "image", absolute),
                ),
            ),
        ),
        details = listOf(
            Fetch(url = "{id}"),
            MakeObject(
                fields = listOf(
                    f("title", ".post-title h1, .post-title h3"),
                    f("image", ".summary_image img", "image", absolute),
                    f("desc", ".summary__content, .description-summary .summary__content, .manga-excerpt"),
                    f("tags", ".genres-content a", many = true),
                    f("author", ".author-content a"),
                    f("status", ".post-status .summary-content", "text", Fix("status")),
                ),
            ),
        ),
        chapters = listOf(
            Fetch(url = "{id}ajax/chapters/", post = true),
            MakeList(
                css = "li.wp-manga-chapter",
                fields = listOf(
                    f("id", "a", "link", path),
                    f("name", "a"),
                    f("number", "a", "text", Fix("number")),
                    f("time", ".chapter-release-date", "text", Fix("date")),
                ),
            ),
        ),
        pages = listOf(Fetch(url = "{chapter}"), MakeValues(read = f("value", ".reading-content img", "image", absolute))),
    )

    fun themesia(base: String) = BlockSource(
        base = base,
        feeds = listOf(Feed("update", "Latest", "update"), Feed("popular", "Popular", "popular")),
        search = listOf(
            Fetch(url = "{base}/page/{page}/?s={query}", emptyUrl = "{base}/manga/?page={page}&order={feed}", next = ".hpage a.r, .pagination a.next"),
            MakeList(css = ".listupd .bs .bsx", fields = listOf(f("mangaId", "a", "link", path), f("title", "a", "attr", attr = "title"), f("image", "img", "image", absolute))),
        ),
        details = listOf(
            Fetch(url = "{id}"),
            MakeObject(
                fields = listOf(
                    f("title", "h1.entry-title"),
                    f("image", ".thumb img", "image", absolute),
                    f("desc", ".entry-content[itemprop=description]"),
                    f("tags", ".mgen a, .seriestugenre a", many = true),
                    f("status", ".tsinfo .imptdt i, .infotable tr:nth-child(1) td:last-child", "text", Fix("status")),
                ),
            ),
        ),
        chapters = listOf(
            Fetch(url = "{id}"),
            MakeList(css = "#chapterlist li", fields = listOf(f("id", "a", "link", path), f("name", ".chapternum"), f("number", ".chapternum", "text", Fix("number")), f("time", ".chapterdate", "text", Fix("date")))),
        ),
        pages = listOf(
            Fetch(url = "{chapter}"),
            Script(
                code = """
                    const m = ${'$'}.__html.match(/ts_reader\.run\((\{[\s\S]*?\})\);/);
                    if (m) return JSON.parse(m[1]).sources[0].images;
                    return ${'$'}('#readerarea img').map((_, el) => ${'$'}(el).attr('data-src') || ${'$'}(el).attr('src')).get();
                """.trimIndent(),
            ),
        ),
    )

    fun json(base: String) = BlockSource(
        base = base,
        search = listOf(
            Fetch(url = "{base}/api/search?q={query}&page={page}", read = "json"),
            MakeList(css = "data", fields = listOf(f("mangaId", "id"), f("title", "title"), f("image", "cover", "text", absolute))),
        ),
        details = listOf(Fetch(url = "{base}/api/manga/{id}", read = "json"), MakeObject(fields = listOf(f("title", "title"), f("image", "cover", "text", absolute), f("desc", "description")))),
        chapters = listOf(Fetch(url = "{base}/api/manga/{id}/chapters", read = "json"), MakeList(css = "data", fields = listOf(f("id", "id"), f("name", "title"), f("number", "number")))),
        pages = listOf(Fetch(url = "{base}/api/chapter/{chapter}", read = "json"), MakeValues(read = f("value", "pages"))),
    )
}
