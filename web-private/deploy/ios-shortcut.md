# iOS Shortcut: "Save with Ace" — exact recipe

Why no `.shortcut` file is shipped: modern iOS only imports
**signed** shortcuts. An unsigned `.shortcut` plist generated here
would fail to import or behave unreliably, and signing requires an
Apple device/Mac. Shipping a broken file would be worse than a
2-minute recipe, so this is recipe-only. (If a Mac is available
later, the shortcut can be created once and shared as a signed
iCloud link; the placeholder to edit then is `ACE_HOSTNAME`.)

Placeholder: `ACE_HOSTNAME` = your tailnet hostname, e.g.
`ace-web.tail1234.ts.net` (exact value from `tailscale serve
status` on the VM, also recorded in the server `.env`).

## Create it (once, ~2 minutes)

1. Open **Shortcuts** on the iPhone → **+** (new shortcut).
2. Rename it to **Save with Ace** (tap the name at the top).
3. Tap **ⓘ** (shortcut settings) → enable **Show in Share Sheet**.
   Under Share Sheet Types, keep **URLs** (and Text) enabled.
4. Add action **URL Encode**:
   - Search "URL Encode", add it.
   - Its input defaults to **Shortcut Input** — keep that.
5. Add action **Text**:
   - Type: `https://ACE_HOSTNAME/?url=`
   - Then tap the variable bar / **Select Variable** and insert
     **URL Encoded Text** (the output of step 4) right after `=`.
   - Result looks like:
     `https://ace-web.tail1234.ts.net/?url=[URL Encoded Text]`
6. Add action **Open URLs**:
   - Input: the **Text** from step 5.
7. Tap **Done**.

## Use it

- In Safari/YouTube/any app: **Share → Save with Ace**.
- Ace opens in Safari with the link prefilled (Tailscale must be
  on). Pick **Best / Smaller / Audio only** → **Download with
  Ace** → when ready, **Save file to Files**.
- In **Files**, open/share the downloaded MP4/M4A to **VLC**.

## Troubleshooting

- **Page doesn't load:** Tailscale is off on the iPhone, or the
  hostname in step 5 doesn't match `tailscale serve status`.
- **Link arrives broken/truncated:** the URL Encode step is
  missing or its input isn't Shortcut Input.
- **Shortcut not in Share Sheet:** re-check step 3, and scroll
  down in the share sheet / Edit Actions to enable it.
- **Login asked every time:** log in once in Safari (not an
  in-app browser), then Add to Home Screen; the session cookie
  persists in Safari.
