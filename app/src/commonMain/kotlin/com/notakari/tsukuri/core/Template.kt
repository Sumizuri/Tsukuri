package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*

// A small starting file for a new source, with every required method in place.
object Template {
    fun create(parent: File, id: String, site: String): File {
        val clean = id.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "")
        require(clean.isNotEmpty()) { "Give the source an id made of letters and numbers" }
        val folder = File(parent, clean)
        require(!File(folder, "index.js").exists()) { "${folder.path} already has an index.js" }
        folder.mkdirs()
        val base = site.trim().trimEnd('/').ifEmpty { "https://example.com" }
        val file = File(folder, "index.js")
        file.writeText(code(base))
        return file
    }

    // The same file for the guide AI apps read.
    fun example(): String = code("https://example.org")

    private fun code(base: String) = """
        |// Source for $base
        |const BASE = '$base';
        |const requests = App.createRequestManager({ rateLimit: { requestsPerSecond: 4 } });
        |
        |function full(address) {
        |  if (!address || /^https?:/i.test(address)) return address || '';
        |  return address.charAt(0) === '/' ? BASE + address : BASE + '/' + address;
        |}
        |
        |async function page(path) {
        |  const response = await requests.schedule(App.createRequest({ url: full(path), method: 'GET' }));
        |  if (response.status >= 400) throw new Error('HTTP ' + response.status + ' for ' + path);
        |  return cheerio.load(response.data);
        |}
        |
        |class Source {
        |  getSourceFeeds() {
        |    return [{ id: 'popular', name: 'Popular' }, { id: 'recent', name: 'Latest' }];
        |  }
        |
        |  async getSearchResults(request, metadata) {
        |    const pageNumber = (metadata && metadata.page) || 1;
        |    const title = (request && request.title) || '';
        |    const path = title ? '/search?q=' + encodeURIComponent(title) + '&page=' + pageNumber : '/list?page=' + pageNumber;
        |    const ${'$'} = await page(path);
        |    const results = ${'$'}('.item').map((_, el) => ({
        |      mangaId: ${'$'}(el).find('a').attr('href'),
        |      title: ${'$'}(el).find('.title').text().trim(),
        |      image: full(${'$'}(el).find('img').attr('src')),
        |    })).get();
        |    return { results, metadata: results.length ? { page: pageNumber + 1 } : undefined };
        |  }
        |
        |  async getMangaDetails(mangaId) {
        |    const ${'$'} = await page(mangaId);
        |    return {
        |      mangaInfo: {
        |        title: ${'$'}('h1').first().text().trim(),
        |        image: full(${'$'}('.cover img').attr('src')),
        |        desc: ${'$'}('.summary').text().trim(),
        |        status: 'UNKNOWN',
        |        tags: ${'$'}('.genres a').map((_, el) => ${'$'}(el).text().trim()).get(),
        |      },
        |    };
        |  }
        |
        |  async getChapters(mangaId) {
        |    const ${'$'} = await page(mangaId);
        |    return ${'$'}('.chapters a').map((i, el) => ({
        |      id: ${'$'}(el).attr('href'),
        |      name: ${'$'}(el).text().trim(),
        |      number: Number((${'$'}(el).text().match(/[\d.]+/) || [])[0]) || undefined,
        |    })).get();
        |  }
        |
        |  async getChapterDetails(mangaId, chapterId) {
        |    const ${'$'} = await page(chapterId);
        |    const pages = ${'$'}('.pages img').map((_, el) => full(${'$'}(el).attr('src'))).get();
        |    return { id: chapterId, mangaId, pages };
        |  }
        |}
        |
        |module.exports = { Source };
        |""".trimMargin()
}
