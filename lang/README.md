# Ace languages

English is the first language. Every English text of Ace for Windows is listed in `en.json`; each other language is
`<code>.json`: `{"language": "vi", "name": "Tiếng Việt", "words": {"English text": "translation"}}`. `index.json` lists
the languages Ace offers from here. Ace for Windows has Vietnamese built in and reads this folder for updates and for
languages people add.

People add or fix a language inside Ace (Settings › Language › Add or edit a language › Share with everyone). Ace
opens a GitHub issue titled `Translation: <name> (<code>)` with the words in a `json` block; the `translations`
workflow checks it (known English texts only, plain text, size limits) and commits it here. New words from anyone are
added at once; changes to words that are already there are applied only when the owner opens the issue.

Keep `{0}`, `{1}` as they are: Ace puts names and numbers there.
