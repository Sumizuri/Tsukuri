# Working with Tsukuri tools

Each job below is a short list of tool calls. Most tools take `repo`. Leave it out to use the repository open in Tsukuri.

## Fix a broken source

1. `check_source` with `quick: true`. Read `summary` and the first item in `problems`.
2. `run_method` for that step, such as `chapters` with a mangaId from `browse`.
3. Look at the page the source reads: `fetch_url`, then `test_selector` with the selector the code uses.
4. `read_file` on the source's `index.js`, then `edit_file` with `edits` for every change at once.
5. `run_method` again, then `check_source` without `quick`.
6. `bump_version` with `patch`. It also fixes the sha256.

If a page answers 403 or 503 with a bot check, try `render_page`. If that times out too, `solve_check` asks the person to pass it.

## Make a new source

1. `guide` with `format`, `api` and `example`.
2. `find_search` on the site, and `fetch_url` on a list page, a title page and a chapter page.
3. `new_source` makes the folder, a starting file and the entry.
4. Write each method with `edit_file`, and run it with `run_method` right after.
5. `syntax_check`, then `check_source`.
6. `update_entry` to set `hosts`, `language` and `capabilities` to what the source really does.

Try `blocks_auto` first. It reads the whole site by itself and makes a block source. A folder with a `blocks.json` can be mended with `blocks_repair`.

## Check a whole repository

1. `check_all`. It can take minutes and sends progress. Use `only` for a few sources.
2. Look at `problems`. `change` says what is new since the last run: newly broken, still broken, fixed or flaky.
3. `source_history` shows whether a source breaks often.

## Before a commit

1. `syntax_check` and `hashes`. `fix_hashes` writes the right sha256 values.
2. `git_status` and `git_diff` to see every change.
3. `git_commit` only when the person allowed git in Tsukuri.

## Rules

- Change only what the job needs, in the style the file already has.
- Never add a host to `hosts` that the site does not use.
- `undo_change` puts a file back as it was before the last change.
