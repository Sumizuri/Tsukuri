package com.notakari.tsukuri.core.auto

// Finds what makes the covers of a site small, such as -300x420 at the end of the name, when the same picture without it opens and is bigger.
class BigCovers(private val judge: Judge, private val base: String) {
    private val marks = listOf("-\\d{2,4}x\\d{2,4}(?=\\.\\w+$)", "\\?(?:.*&)?(?:w|width|h|height|resize|fit|size|q|quality)=.*$", "\\.\\d{2,4}(?:x\\d{2,4})?\\.jpg$", "/resize:[^/]+")

    suspend fun find(covers: List<String>, referer: Boolean): String {
        val from = if (referer) "$base/" else null
        for (mark in marks) {
            val cut = Regex(mark)
            val some = covers.filter { cut.containsMatchIn(it) }
            if (some.size < covers.size * 0.7 || some.isEmpty()) continue
            val picks = listOf(some.first(), some[some.size / 2]).distinct()
            if (picks.all { small -> (judge.size(cut.replace(small, ""), from) ?: 0) > (judge.size(small, from) ?: Int.MAX_VALUE) }) return mark
        }
        return ""
    }
}
