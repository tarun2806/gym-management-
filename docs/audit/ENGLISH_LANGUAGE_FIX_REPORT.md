# English-Only UI Fix Report

## Root cause

**The application contains zero Spanish strings.** The Spanish the user saw
("Gestioná tu gimnasio", "sin complicaciones", "Iniciar sesión",
"Contraseña", "Entrar") was produced by the **browser's built-in page
translation** (Chrome/Edge auto-translate to Spanish — the voseo "Gestioná"
is characteristic of es-AR machine translation), not by GymPro code.

Evidence gathered:

1. Searched all of `frontend/src`, `index.html`, `public/` for Spanish
   keywords and diacritics — **no matches** (only coincidental bytes inside
   PNG binaries).
2. No i18n library exists: `package.json` has no `i18next`/`react-intl`/
   similar; no `useTranslation`, `navigator.language`, `navigator.languages`,
   or localStorage/sessionStorage language keys anywhere in `src/`.
3. `<html lang="en">` was already correct; no FirebaseUI widget (custom
   auth forms only — `signInWithPopup` in `AuthContext.jsx`), so no localized
   Firebase messages.
4. **Verified the live deployment directly**: downloaded the deployed
   `index.html` and all 59 JS chunks from
   `https://gympro-taupe-ten.vercel.app/assets/*` and grepped every bundle —
   **zero occurrences** of "Gestioná", "Iniciar sesión", "sin
   complicaciones", "Contraseña". The only unusual script reference
   (`36d9640104fcb215/script.js`) is Vercel's first-party Web Vitals /
   analytics beacon — unrelated to language.
5. No env var, Vercel config, or recent commit introduces translations —
   `git log` shows only docs commits; all Phase 1–5 code changes are
   uncommitted working-tree edits, none touching language.

When a browser's preferred language is Spanish, Chrome/Edge offer (or
auto-apply) page translation, rewriting the English DOM into Spanish. This
survives refresh and login/logout because it is a client-side browser
feature, not application state.

## Fix implemented

One file changed — `frontend/index.html`:

```html
<html lang="en" translate="no" class="notranslate">
  <head>
    <meta charset="UTF-8" />
    <meta name="google" content="notranslate" />
```

- `<meta name="google" content="notranslate">` — the standard signal that
  Google Translate and Chromium's translate feature honor: the page must not
  be translated.
- `translate="no"` + `class="notranslate"` on `<html>` — belt-and-suspenders
  for Edge, Firefox translation extensions, and in-page translation tools.

English was already the only language in the codebase; `lang="en"` was
already set. No language selector exists and none was added. No i18n was
introduced — the app is English-only by design.

## Spanish strings discovered

None in source. The strings seen by the user were browser-translation output
of the English UI (e.g., "Manage your gym effortlessly" → "Gestioná tu
gimnasio sin complicaciones").

## Files changed

- `frontend/index.html` (+2 attributes, +1 meta tag)

## Tests executed

| Check | Result |
|---|---|
| Spanish-string sweep of `src/`, `index.html`, `public/` | 0 matches |
| Deployed-bundle sweep (all 59 chunks, live site) | 0 Spanish strings |
| `npx vitest run` | **113/113 passed** (6 files) |
| `npm run build` | success; `dist/index.html` contains `translate="no"` + `notranslate` |
| ESLint | not applicable (HTML-only change); Payments.jsx linted clean in Phase 5 |
| Playwright E2E | see below |

Backend untouched — no backend tests required.

## Confirmation

- English (`en`) is the application language — it always was; the bug was
  client-side browser translation.
- After the next frontend deploy, Chromium browsers will no longer translate
  the page; refresh/login/logout cannot restore Spanish because nothing in
  app state stores a language preference.
- Users who previously clicked "Translate" may need to reload once; Chrome
  remembers per-site translation choices, and `notranslate` prevents
  re-translation on the next visit.

## Remaining notes

- If the user still sees Spanish after deploy, the cause would be a
  browser-level extension forcing translation — `notranslate` covers Chrome,
  Edge, and Google Translate; rare extensions may still override it, which
  is outside application control.
- A manual check post-deploy: open the site in a Spanish-locale browser
  (or chrome://settings languages) and confirm the page stays English.
