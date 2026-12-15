<p align="center">
  <img src="assets/logo.png" alt="Student Renewal Reminders Logo" width="84" />
</p>

<h1 align="center">Student Renewal Reminders</h1>

<p align="center">
  <strong>An offline Windows desktop dashboard for university International Student Offices to track student visa renewals, passport expiries, and reminder emails.</strong>
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/Platform-Windows%2010%20%2F%2011-0078D6?style=flat-square" />
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21%20(Zero%20External%20Libraries)-3f7a8c?style=flat-square" />
  <img alt="Offline" src="https://img.shields.io/badge/Privacy-100%25%20Offline%20Local%20Storage-4c9a6a?style=flat-square" />
</p>

---

## Key Features

### 1. Global View (3D Globe & 2D World Map)
- **Interactive HD 3D Earth Globe** with offline satellite imagery, vector country borders, and animated arcs flying to your university campus.
- **2D Flat World Map Toggle** for viewing every country at once or capturing presentation slides.
- **Country Zoom & Student Drawer:** Click any country pill to smoothly zoom in, inspect live `<COUNTRY> AT A GLANCE` stats, filter by urgency, and jump straight to any student's details.
- **Instant Search-to-Fly (`Ctrl+K`):** Type a student or country name to fly directly there on the map.
- **Presentation Mode (`F11`):** Hides toolbars and cycles through top countries automatically for office displays or management demos.

### 2. Executive Dashboard
- Live KPI cards: **Students**, **Countries**, **Emails due**, **Submitted to EMGS**, and **Passports expiring (6 months)**.
- **Students by country**, **Visa expiries by month** (next 12 months), **Application status pipeline**, and **Next visa expiries** list.
- **One-click PDF Dashboard Report** export.

### 3. Student List & Workflow Tools
- **Smart Import** from Excel (`.xlsx`), CSV, or Word (`.docx`) with automatic column detection and change preview.
- Full tracking for **Study status**, **Application status** (including EMGS stages), **Clickable document checklist**, **Notes**, **History**, **Undo**, and **Bulk actions**.
- **Email Drafts** from customizable templates (opens directly in Outlook / your default mail app).
- **Daily 9:00 AM Windows Notifications** (optional, via Windows Task Scheduler) so no deadline is missed.

### 4. White-Label Ready for Any University
- Open **University** settings (on the **Global** or **Dashboard** tab) to customize your **University Name**, **Campus City & Globe Coordinates** (12 quick presets + custom lat/lng), **Student Email Label**, and **Official Logo** — no code changes required.

---

## Quick Start (Windows)

1. Click **Code → Download ZIP** on this page and extract the folder.
2. Double-click **`Setup.exe`**.
   - Automatically checks for Java 21 (and installs **Temurin JDK 21** if missing).
   - Builds **`Student Renewal Reminders.exe`** right in the main folder and optionally adds a **Desktop shortcut**.
3. Open **`Student Renewal Reminders.exe`**.

> **Windows SmartScreen note:** Because the app is not code-signed, Windows may show *"Windows protected your PC"* the first time you run `Setup.exe` or `Student Renewal Reminders.exe`. Click **More info → Run anyway**.

You can also download prebuilt installers directly from the **[Releases](../../releases)** tab whenever a release tag (e.g. `v3.2`) is published.

---

## Privacy, Safety & Laptop Performance

- **100% Offline:** Zero cloud servers, zero external API calls, and zero third-party libraries. All Earth textures and map borders are bundled inside the app.
- **Local Data & Automatic Backups:** Student records stay on your PC in `%APPDATA%\StudentRenewalReminders\renewal_data.json` with atomic writes, 14-day automatic daily backups, optional second backup folder, and pre-restore safety copies.
- **Built for Everyday Office Laptops:**
  - Single-instance lock prevents accidental data overwrites if opened twice.
  - 3D globe drops to **0% CPU** when minimized, unfocused, or on other tabs.
  - Responsive layout scales cleanly across `1366×768`, 125%–150% Windows scaling, half-screen windows, and 4K monitors.
  - Import protection blocks XXE/DTD attacks and caps oversized files safely.

---

## Project Structure

```text
├── Setup.exe                       # One-click Windows setup launcher
├── setup/Setup.cs                  # Source for Setup.exe
├── src/rr/                         # Pure Java 21 Swing application
│   ├── GlobalView.java             # 3D Globe, 2D Map, Country Drawer & Presentation Mode
│   ├── CountryGeo.java             # Offline country coordinates & alias lookup
│   ├── Dashboard.java              # Executive dashboard & charts
│   ├── App.java                    # Main window, Student list & filters
│   ├── Store.java                  # Atomic JSON storage, backups & university branding
│   └── ...                         # Importer, Xlsx, PdfExport, Mail, Notifier, Theme
├── src/resources/                  # Bundled offline Earth texture, borders & coordinates
├── src/test/AppTest.java           # Automated unit test suite (41 tests)
├── assets/                         # App icons (logo.ico, logo.png)
├── docs/USER_GUIDE.txt             # Staff user guide
└── .github/workflows/              # Automated Windows installer & portable ZIP releases
```

---

## Automatic Releases (GitHub Actions)

Pushing a version tag (or running **Build Windows installer** from the **Actions** tab) automatically compiles, runs all 41 unit tests, builds `Student Renewal Reminders Setup.exe` and `Student-Renewal-Reminders-portable.zip`, and attaches them to a GitHub Release:

```bash
git tag v3.2
git push origin v3.2
```
