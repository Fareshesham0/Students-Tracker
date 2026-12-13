# Siswa Global

A web dashboard for international student visa renewals, built on the same rules and data layout as the
Student Renewal Reminders app in this repository. Students are shown on a 3D globe, grouped by country,
with the ones that need action today highlighted.

## Features

- 3D globe with an arc from each country that has students due today; click a country for its stats and list
- "Due today" list, search (Ctrl+K), student card with documents, profile and history
- Edit any detail, add students, archive / restore, bulk actions, undo the last 20 changes (Ctrl+Z)
- Import a university list from **CSV, Excel (.xlsx / .xls) or Word (.docx)** with a preview: new students,
  updates (old → new), duplicates, unreadable dates or emails, and country spelling fixes
- One-click import of the Student Renewal Reminders data file
- Safe saving (atomic writes), a daily backup (last 14 kept), manual backups and restore
- Reminder email drafts, dark and light themes

## Run

Needs Node.js 20 or newer.

```
npm install
npm run dev
```

Then open http://localhost:5173.

The page shows demo data until you add or import students. Your data is saved in
`%APPDATA%\SiswaGlobal\renewal_data.json` (same layout as the desktop app's file); set `SG_DATA` to use another
folder. The desktop app's own file (`%APPDATA%\StudentRenewalReminders`, or `RR_DATA`) is only ever read.

## Code

- `src/main.js`: panels, student card, list, dialogs, editing and undo
- `src/globe.js`: the Earth, arcs, labels and camera
- `src/data.js`: reminder rules (same as `rr/Util.java`) and demo data
- `src/import/`: file readers (CSV, xlsx, xls, docx) and the import rules (same as `rr/Importer.java`, plus checks)
- `server/store.mjs`: the data file: validation, atomic save, history, backups
- `vite.config.js`: the local API the page uses (`/api/data`, `/api/ops`, backups, import)

## Tests

```
npm test            # unit tests
npm run test:e2e    # browser tests (needs Google Chrome)
npm run check       # both, plus a production build
```

Tests only use fake data.

Earth textures load from the three.js examples on jsDelivr; without internet a plain globe is shown.
