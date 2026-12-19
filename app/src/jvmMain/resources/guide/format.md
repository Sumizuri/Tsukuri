# The source format

A repository is a folder with `versioning.json` and one folder per source.
Each source folder holds `index.js`. The folder name is the source id.

## index.js

The file defines `class Source` and ends with `module.exports = { Source };`.
It runs in QuickJS with the `App` API, `cheerio` and `CryptoJS`. There is no `URL` class, no `fetch` and no DOM.
All network goes through a request manager:

```js
const requests = App.createRequestManager({ rateLimit: { requestsPerSecond: 4 } });
const response = await requests.schedule(App.createRequest({ url, method: 'GET', headers: {} }));
// response.status, response.data (text), response.headers
const $ = cheerio.load(response.data);
```

## Methods and what they return

| Method | Gives back |
| --- | --- |
| `getSourceFeeds()` | `[{ id, name }]` right away. Not async, no network. |
| `getSearchResults(request, metadata)` | `{ results: [title], metadata }`. `request.title` is the search text, `request.feed` the feed id, `request.tags` picked genres. `metadata` is what the last page gave back, or nothing for page 1. Give `metadata` as an object such as `{ page: 2 }`, or `undefined` when there is no next page. |
| `getMangaDetails(mangaId)` | `{ mangaInfo: { title, image, desc, status, author, tags } }` |
| `getChapters(mangaId)` | `[{ id, name, number, time, group, volume }]`, newest first |
| `getChapterDetails(mangaId, chapterId)` | `{ id, mangaId, pages: [address] }`. A page may also be `{ url }`. A novel chapter is `{ id, mangaId, pages: [], text }` with the whole chapter in `text`. |
| `getSearchTags()` | `[{ id, label }]`, or groups `[{ id, label, tags: [{ id, label }] }]` |
| `getVideos(mangaId, chapterId)` | `[{ url, quality, headers }]` for video sources. Never an empty list: throw an Error with the reason. |
| `getChapterDates(mangaId)` | `{ chapterId: time }` when dates load apart from the list |

A title in results is `{ mangaId, title, image }`. `mangaId` must be text. A title may also have `ageRating` as a number, never `contentRating`.

## Rules the apps follow

- `image` and page addresses must be full addresses that start with http or https.
- `status` is one of ONGOING, COMPLETED, HIATUS, CANCELLED, UNKNOWN.
- Chapter `time` is in milliseconds, not seconds. Chapter `number` is a number.
- Use `desc`, not `description`. Use `name` on chapters, not `title`. Use `mangaId` on titles, not `id`. Use `image`, not `coverURL`. Use `id` on chapters, not `chapterId`.
- Chapter ids must be unique text. `name`, `group` and `volume` are text, `number` and `time` are numbers.
- `metadata` for the next page must be an object or nothing. A number or text there breaks the whole page.
- Pictures that need a referer: set `referer` on the chapter details.
- Throw an `Error` with a clear reason instead of returning an empty list when something went wrong.

## versioning.json entry

```json
{
  "id": "folder-name",
  "name": "Shown name",
  "version": "1.0.0",
  "medium": "comics",
  "website": "https://example.org",
  "language": "en",
  "capabilities": ["search", "genres"],
  "hosts": ["example.org", "cdn.example.org"],
  "settingsSchema": [{ "type": "select", "key": "lang", "label": "Language", "options": [{ "value": "en" }] }],
  "sha256": "hash of index.js"
}
```

- `medium` is comics, novel, anime or both.
- Raise `version` on every change to index.js.
- `sha256` must match the file. Fix it with the fix_hashes tool.
- `hosts` lists every host the source may call. Requests to other hosts are refused.

## Settings and saved values

- `App.getSourceSetting(key)` reads a value from settingsSchema.
- `App.createSourceStateManager()` keeps values between runs with `store(key, value)` and `retrieve(key)`.

## Browser

- `App.executeInWebView({ url, script, timeoutMs })` runs a script in a real page. The script calls `window.__reportResult(value)`. It answers `{ value }` or `{ error }`.
- `App.requestBrowserVerification({ url })` asks a person to pass a bot check.
