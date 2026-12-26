# Blocks

A block source is a `blocks.json` beside `index.js`. Tsukuri writes a plain `index.js` from it, which runs anywhere with no Tsukuri.

## The file

- `base`: the site address.
- `rate`: requests per second.
- `feeds`: the rows of the source's home.
- One chain of blocks per method: `search`, `details`, `chapters`, `pages`.
- Optional chains: `genres` and `sorts` give a list of `id` and `label`, and `videos` takes the place of `pages` for episodes.
- `bigCover`: what is cut out of a cover's address to get the big picture, for people who pick high quality covers.

## Blocks

| Block | What it does |
| --- | --- |
| `fetch` | Loads an address. `{base}`, `{query}`, `{page}`, `{feed}`, `{genre}`, `{sort}`, `{id}` and `{chapter}` are filled in, and `{skip.20}` counts items instead of pages. It can use the browser. With `all` it joins every next page. `headers` has one header on each line. A `body` that starts with `{` is sent as JSON. |
| `given` | A list written by hand, for genres or orders the site does not list. |
| `streams` | Finds the videos of an episode: in the page, in its scripts, and in the players it frames. `css` points at the server buttons. |
| `dig` | Finds JSON after a mark in the scripts of a page, or every address with a piece of text. |
| `visit` | Opens the address of each item and adds more fields to it. |
| `list` | Picks repeating items with a CSS selector, and a field per item. |
| `object` | Picks one value per field from the page. |
| `values` | Picks a list of values, such as page pictures. |
| `text` | The paragraphs of a novel chapter. |
| `keep` | Keeps only the items that match. |
| `arrange` | Turns a list around, sorts it by a field, or numbers it. |
| `unscramble` | Tells the app how to put cut up pages back together. |
| `choose` | Two chains, picked by a test: nothing found so far, a part is on the page, there is a search text, a genre or an order was picked, or the value has a text. |
| `save` | Remembers the value under a name, for `{saved.name}` and for `combine`. It can go back to the page after. |
| `combine` | Joins a remembered value with the value so far. |
| `script` | A small piece of JavaScript for what blocks cannot say. |

A `list` and a field can have `or`: more selectors that are tried when the first one finds nothing.

## Fields

A list or object can fill these. Empty ones are left out.

- Titles: `title`, `image`, `author`, `artist`, `desc`, `status`, `tags`, `altTitles`, `rating`, `year`, `ageRating` (0, 16 or 18), `publisher`, `views`, `banner`, `related`, `cast`.
- Chapters: `id`, `name`, `number`, `time`, `volume`, `group`, `language`, `season`, `thumbnail`, `duration`, `locked`, `unlockAt`.

`related` and `cast` have `fields` of their own, read from each match. The fixes `count`, `length` and `age` turn texts like 1.2K, 12:30 and 18+ into numbers.

## Genres and orders

Give `genres` or `sorts` a chain, then give the `fetch` of the search a `genreUrl` with `{genre}` in it, or a `sortUrl` with `{sort}`. They are used when something was picked and there is no search text.
When a genre needs other blocks than the search, use a `choose` with the test `genre` or `sort` instead.
A part of an address such as `genre={genre}` goes away when nothing is picked, and `genre[]={genre}` is repeated for each picked genre.

## Let Tsukuri read the site

`blocks_auto` walks a site by itself: the list, the search, the genres, the orders, the details, the chapters and the pages or videos. It follows clear rules and uses no AI.
It runs what it made and says how sure it is of each part. Give it a `folder` to write the source, or `add` to put it into the repository with its entry: language, rating, kind, icon and what it can do.

A site that asks for a bot check stops the walk. The person has to pass the check first with `solve_check`.

## Mend a broken source

`blocks_repair` runs every part and compares it with what the source gave when it last worked. It mends only what broke:
a moved site, a lost field, or a part that finds nothing. Without `apply` it only tells what it would change.

When it says that titles have other addresses now, tell the person. Titles people saved from the source may not open.

## Working with blocks

1. `blocks_auto` with a `folder`. When it cannot read the site, `blocks_new` makes a folder with a template.
2. `blocks_run` runs one method and shows the data each block gave.
3. Edit `blocks.json` with `edit_file`, then run again.
4. `blocks_suggest` finds selectors for text you can see on a page.
5. `blocks_write` writes index.js when the blocks work.
