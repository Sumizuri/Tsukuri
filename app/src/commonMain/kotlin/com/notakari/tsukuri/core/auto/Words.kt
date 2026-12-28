package com.notakari.tsukuri.core.auto

// The words sites use for the same things, in several languages, and how alike two names are.
object Words {
    private const val ChapterNames = "chapters?|chap|ch|[eé]pisodes?|epis[oó]dios?|episodi|ep|folge|серия|tập|cap[ií]tulo|cap|chapitre|kapitel|bölüm|глава|chương|bab|part"
    private val chapterText = Regex("(?i)(?:^|[^\\p{L}])(?:$ChapterNames)[\\s._:/#-]*\\d|第\\s*\\d+")
    private val chapterPath = Regex("(?i)(?:^|[/_=&?-])(?:$ChapterNames|c)[-_/=]?\\d+|^/(?:chapters?|episodes?|viewer)/[^/]+$|/(?:ver|watch|read|leer|lire|xem|play)/[^/]+/\\d+(?:[.-]\\d+)?/?$")
    private val number = Regex("\\d+(?:\\.\\d+)?")
    private val namedNumber = Regex("(?i)(?:$ChapterNames|#)[\\s._:/#-]*(\\d+(?:[.-]\\d{1,2}(?!\\d))?)")

    val date = Regex(
        "(?i)\\b(ago|today|yesterday|just now)\\b|\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+\\d|" +
            "\\b\\d{1,2}(st|nd|rd|th)?[\\s-]+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)|\\b\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{1,4}\\b|^\\d+\\s*(mins?|hours?|days?|weeks?|months?|years?|[smhdwy]|mo)$" +
            "|\\b(hace|h[aá]|il y a) \\d+|\\d+\\s*\\p{L}+ (atr[aá]s|(yang )?lalu|[oö]nce|trước|назад)|\\d+\\s*(秒|分|時間|小时|日|天|週間|周|ヶ月|个月|年)前|\\d{4}年\\d{1,2}月|\\b(hoy|ayer|hoje|ontem|hier|aujourd'hui|kemarin|bug[uü]n|hôm nay|hôm qua|сегодня|вчера)\\b" +
            "|\\b\\d{1,2} (de )?\\p{L}{3,10}\\.?,? (de )?20\\d{2}\\b|\\b\\p{L}{3,10}\\.? \\d{1,2},? 20\\d{2}\\b",
    )
    val status = Regex("(?i)^\\W*(ongoing|on going|publishing|releasing|updating|completed?|finished|ended|hiatus|on hold|paused|cancell?ed|dropped|discontinued|en (curso|emisi[oó]n|cours)|em (andamento|lan[cç]amento)|finalizad[oa]|completad?o|conclu[ií]d[oa]|terminad[oa]|termin[eé]|en pausa|pausad[oa]|cancelad[oa]|berjalan|tamat|selesai|devam ediyor|tamamland[ıi]|in corso|abgeschlossen|laufend|đang tiến hành|đang ra|hoàn thành|онгоинг|завершен|продолжается|连载中?|已完结|完結|連載中|مستمرة?|مكتملة?)(\\s+(series|manga|manhwa|manhua|comic|novel|webtoon|anime|show))?\\W*$")
    val next = Regex("(?i)^\\W*(next|next page|older|older posts|load more|more|siguiente|suivant|pr[oó]xim[oa]|nächste|weiter|avanti|successiv[oa]|berikutnya|selanjutnya|sonraki|tiếp|trang sau|вперед|далее|下一页|次へ|التالي)?\\s*(»|›|>|→)*\\W*$")
    val allChapters = Regex("(?i)\\b(all|full|complete|view|see|show)\\b.{0,12}\\b(chapters?|episodes?)\\b|^\\W*(chapter|episode)s?\\s*(list)?\\W*$|table of contents")

    val season = Regex("(?i)(season|staffel|temporada|saison|sezon|stagione|musim|сезон)")

    // Links that lead to a page with titles.
    val feeds: List<Triple<String, String, Regex>> = listOf(
        Triple("latest", "Latest", Regex("(?i)\\b(latest|recent|recently|updated|updates?|new releases?|recientes|novedades|actualizad|atualizad|terbaru|derni[eè]re?s?|neueste|g[uü]ncel)|[uú]ltim[oa]s|mới (nhất|cập nhật)|обновлен|новинки|最新|新着|أحدث")),
        Triple("popular", "Popular", Regex("(?i)\\b(popular|trending|hot|top|best|ranking|most (viewed|read)|populares|populaires?|beliebt|terpopuler|trend|m[aá]s (vist|le[ií]d)os|mais (vist|lid)os|top manga)\\b|phổ biến|популярн|人気|热门|الأكثر")),
        Triple("new", "New", Regex("(?i)\\b(new|newest|added|nuev[oa]s?)\\b")),
        Triple("completed", "Completed", Regex("(?i)\\b(completed?|finished|finalizad|conclu[ií]d|tamat|termin[eé]s?|tamamlanan)|hoàn thành|завершен|完结|完結")),
        Triple("all", "All", Regex("(?i)\\b(all|browse|directory|library|catalog(ue)?|manga list|comics?|series|mangas?|novels?|webtoons?|animes?|shows|movies|dramas?|list|explore|discover|tod[oa]s|biblioteca|directorio|cat[aá]logo|lista|daftar|tous|biblioth[eè]que|alle|hepsi|elenco|proyectos|obras)\\b|danh sách|каталог|t[uü]m[uü]|一覧|全部|القائمة")),
    )

    private val titleHints = setOf("manga", "comic", "comics", "series", "title", "titles", "novel", "novels", "book", "books", "webtoon", "webtoons", "manhwa", "manhua", "fiction", "story", "stories", "serie", "obra", "work", "works", "read", "info", "detail", "details", "anime", "show", "shows", "movie", "movies", "drama", "dramas", "donghua", "film", "films")
    private val otherHints = setOf(
        "genre", "genres", "tag", "tags", "category", "categories", "author", "authors", "artist", "artists", "login", "register", "signup", "signin", "account", "user", "users", "profile", "page", "search",
        "news", "blog", "forum", "forums", "discussion", "discussions", "thread", "threads", "topic", "topics", "community", "communities", "review", "reviews", "comments", "character", "characters", "studio", "studios", "actor", "actors", "actress", "director", "country", "faqs", "guide", "guides", "article", "articles", "contact", "about", "privacy", "terms", "dmca", "help", "faq", "wp-content", "group", "groups", "team", "status", "year", "random", "bookmark", "bookmarks", "history", "publisher", "language", "hot", "latest", "ranking", "directory", "advanced", "donate", "shop", "cart",
    )

    private val filler = Regex("(?i)\\b(most|the|by|tv|airing|recently|release[sd]?|rated|viewed|watched|on|air|a-?z|list|week|month|day|weekly|monthly|daily|schedule|upcoming|popular|random|home|dub(bed)?|sub(bed)?|ova|ona|special|more|view|see|full|online|free|read|watch)\\b")

    // True for menu links such as most-popular, which have an address like a title.
    fun menu(path: String): Boolean {
        val name = path.substringBefore('?').trim('/')
        if ('/' in name || name.isEmpty() || name.length > 40) return false
        val words = name.substringBeforeLast(".htm").replace(Regex("[-_]"), " ")
        return feeds.fold(words) { all, f -> f.third.replace(all, " ") }.replace(filler, " ").isBlank()
    }

    fun looksChapter(text: String): Boolean = text.length < 200 && chapterText.containsMatchIn(text)

    fun pathLooksChapter(path: String): Boolean = chapterPath.containsMatchIn(path) || chapterText.containsMatchIn(path)

    // How much an address looks like the page of a title, above or below zero.
    fun pathHint(path: String): Int {
        val parts = path.substringBefore('?').lowercase().split('/').filter { it.isNotBlank() }
        val first = parts.dropLast(1).toSet() + if (parts.size == 1) setOf(parts.first().substringBefore('.')) else emptySet()
        return when {
            first.any { it in otherHints } -> -1
            first.any { it in titleHints } -> 1
            else -> 0
        }
    }

    fun chapterNumber(text: String): Double? {
        namedNumber.find(text)?.let { return it.groupValues[1].replace('-', '.').toDoubleOrNull() }
        return number.find(text)?.value?.toDoubleOrNull()
    }

    // True for a list with the oldest first. Parts such as 1a and 1b share a number, so only steps up and down count.
    fun rising(numbers: List<Double>): Boolean {
        val steps = numbers.zipWithNext().map { (a, b) -> b.compareTo(a) }.filter { it != 0 }
        return numbers.size > 2 && steps.count { it > 0 } > steps.size * 0.6
    }

    fun words(text: String): List<String> = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }

    // How much of the shorter name is in the longer one, from 0 to 1, with a little off for what is extra.
    fun alike(a: String, b: String): Double {
        val x = words(a).toSet()
        val y = words(b).toSet()
        if (x.isEmpty() || y.isEmpty()) return 0.0
        val both = x.count { it in y }.toDouble()
        return (both / minOf(x.size, y.size)) * (0.6 + 0.4 * both / maxOf(x.size, y.size))
    }

    // How much a name fits the last part of an address, which is often the name with dashes.
    fun fitsAddress(name: String, url: String): Double {
        val last = url.substringBefore('?').trimEnd('/').substringAfterLast('/').substringBeforeLast(".htm")
        val slug = words(last).filter { w -> w.any { it.isLetter() } }.toSet()
        val own = words(name).toSet()
        if (slug.isEmpty() || own.isEmpty()) return 0.0
        return own.count { it in slug }.toDouble() / own.size
    }
}
