# Blocks

A block source is a `blocks.json` beside `index.js`. Tsukuri writes a plain `index.js` from it, which runs anywhere with no Tsukuri.

## The file

- `base`: the site address.
- `rate`: requests per second.
- `feeds`: the rows of the source's home.
- One chain of blocks per method: `search`, `details`, `chapters`, `pages`.

## Blocks

| Block | What it does |
| --- | --- |
| `fetch` | Loads an address. `{base}`, `{query}`, `{page}`, `{feed}`, `{id}` and `{chapter}` are filled in. It can use the browser. |
| `list` | Picks repeating items with a CSS selector, and a field per item. |
| `object` | Picks one value per field from the page. |
| `values` | Picks a list of values, such as page pictures. |
| `keep` | Keeps only the items that match. |
| `script` | A small piece of JavaScript for what blocks cannot say. |

## Working with blocks

1. `blocks_new` makes a folder from a site address. It detects the template.
2. `blocks_run` runs one method and shows the data each block gave.
3. Edit `blocks.json` with `edit_file`, then run again.
4. `blocks_suggest` finds selectors for text you can see on a page.
5. `blocks_write` writes index.js when the blocks work.
