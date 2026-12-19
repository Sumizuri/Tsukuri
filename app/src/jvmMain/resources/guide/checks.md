# Checks

A check runs a source the way an app would and reports every problem.

## Full check

Every feed (up to 12), page 1 and page 2 of browse, search, a genre filter, each setting value, details, the newest and the oldest chapter, chapter pages, chapter dates, related titles and the icon.
Each step waits 400 ms, so sites are not flooded. A source has 300 seconds in all.

## Quick check

Load, one feed, search, details, chapters and one chapter.

## Outcomes

- `Pass`: everything worked.
- `Warn`: it works, with small problems such as missing descriptions or empty genres.
- `Fail`: a step a person needs is broken.

## Check all

Runs many sources at once, each in its own engine, with a time limit and one retry.
Each run is saved. The next run says what newly broke, what got fixed, what is still broken and what is flaky.

## Fixing a broken source

1. Run `check_source` and read the first failing step.
2. Run that method with `run_method` and read the result, its field problems and its requests.
3. Use `fetch_url` or `test_selector` on the page the source reads, to see what changed on the site.
4. Edit index.js with `edit_file`. Keep the style of the file.
5. Run the method again, then `check_source`.
6. Raise the version with `bump_version`, which also fixes the hash.
