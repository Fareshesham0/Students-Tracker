# Siswa Global V2

This separate desktop dashboard runs locally in a browser. It requires Node.js and a WebGL-capable browser. The globe uses local Natural Earth land data from world-atlas. Fonts and map data are bundled with the app.

## Run on Windows

Open PowerShell in this folder. On a new installation, run `npm.cmd ci` once. Start the app with `npm.cmd run dev` and open [the dashboard](http://127.0.0.1:5174/). Keep PowerShell open while using the app. Press Ctrl+C there to stop it.

The local server handles saving and backups. Opening the built HTML directly will not start that server.

## Try the dashboard

The first launch shows demo records. Expand the sidebar using the chevron, then select **Import list** or drag in `test/fixtures/university-clean.csv`. Review the 40 fictional students. Cancel to leave storage unchanged, or confirm to save them in V2. Use Ctrl+Z immediately after importing to undo. The messy CSV in the same folder exercises the review filters.

Use Ctrl+K to search. Select a student to open the profile. **Back to list** restores the list position. Use the sun or moon in the header to change themes.

## Storage and checks

V2 stores its own records and backups under `%APPDATA%\SiswaGlobalV2`. The optional legacy importer reads from StudentRenewalReminders. Keep the V2 data directory separate from the original app. Automated browser tests use temporary folders with fictional records.

- `npm.cmd test` runs the unit tests.
- `npm.cmd run test:e2e` runs Chrome tests on ports 5298 and 5299.
- `npm.cmd run build` compiles the frontend.
