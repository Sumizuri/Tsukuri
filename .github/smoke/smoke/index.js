// A made-up source for the build. It reads a page kept in this file, so it needs no network and breaks only when the engine does.
const PAGE = '<ul><li data-id="one">The engine works</li></ul>';

class Source {
  getSourceFeeds() {
    return [{ id: 'all', name: 'All' }];
  }

  async getSearchResults() {
    const $ = cheerio.load(PAGE);
    const results = $('li').toArray().map((item) => ({
      mangaId: $(item).attr('data-id'),
      title: $(item).text(),
      image: 'https://example.org/cover.png',
    }));
    return { results };
  }

  async getMangaDetails(mangaId) {
    return { mangaInfo: { title: 'The engine works', image: 'https://example.org/cover.png', desc: mangaId, status: 'COMPLETED' } };
  }

  async getChapters() {
    return [{ id: '1', name: 'Chapter 1', number: 1 }];
  }

  async getChapterDetails(mangaId, chapterId) {
    return { id: chapterId, mangaId, pages: ['https://example.org/1.png'] };
  }
}

module.exports = { Source };
