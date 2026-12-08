# Changelog

Derived from the Git history (`git log`). Dates are commit dates. Pre-release debug builds only; no signed releases exist.

## 2026-12-08 — Android 1.14.0 / Windows 0.10.0 (اكتشاف بالإعلان)
- كل جهاز بيعلن عن نفسه على الواي فاي (UDP multicast 224.0.0.167:53318 + broadcast) كل ~4 ثواني، والتاني بيتعلّم العنوان تلقائي من غير مسح ولا كتابة. الإعلان موقّع بـHMAC بسر الربط (السر نفسه مش بيتبعت).
- الموبايل بياخد MulticastLock وهو مفتوح، وأول ما يسمع الكمبيوتر بيحدّث العنوان ويبدأ التبادل.
- التشخيص (على الجهتين) بيقول هل الإعلانات بتوصل ولا الراوتر بيمنعها.

## 2026-12-05 — v1.10.1 (UI batch 2: simpler home)
- الرئيسية: بانر صحة بسطر واحد (بيظهر لو فيه مشاكل بس)، شرايح فلتر أفقية بدل قايمة الأنواع، وفولدرات كبطاقات أفقية. الحسابات بتظهر أسرع.

## 2026-12-05 — v1.10.0 (UI batch 1)
- صف العنصر: زرار نسخ واحد 48dp بقايمة (الباسورد / اليوزر / OTP / المفضلة) بدل 4 أزرار؛ النجمة مؤشر صغير.
- الإيموجي في قايمة الأنواع بقت أيقونات.
- مقاسات موحّدة: زوايا 12/16/24/28 ومسافات 8/12/16.

## 2026-12-05 — v1.9.2 (security P0)
- قفل تلقائي على مستوى العملية كلها (حتى لو الـactivity اتقفلت) وعند إطفاء الشاشة.
- حدود على بارامترات Argon2 في ملفات الخزنة المستوردة.
- عدّاد محاولات الـPIN بيتحفظ قبل الفحص.
- كتابة الخزنة بـfsync + نسخة .bak + نسخة قبل الاستيراد.

## 2026-11-19 — v1.9.1
- شريط الحالة (الساعة/البطارية/الكاميرا) وشريط التنقل بنفس لون التطبيق (edge-to-edge) + شاشة الماسح بنفس الألوان.

## 2026-11-19 — v1.9.0 + Windows 0.6.0 + Extension 0.8.1 (one design language)
- نفس الـtokens في الثلاثة: الخلفية والبنفسجي/السيان وألوان الحالة (ضعيف/متوسط/كويس/قوي/مفضّل) ونصف أقطار 14/20/26 ومسافات 4/8/12/16/24.
- ويندوز: تبويبات وشرائح بنفس شكل شرائح الموبايل، قوايم منسدلة موحّدة، عناوين أقسام الإعدادات، وفلتر الأنواع في قايمة الخزنة.
- الموبايل: ألوان الحالة والتدرجات اتنقلت لـ K2Colors بدل ألوان مكتوبة في أماكن متفرقة.

## 2026-11-19 — v1.8.1
- فلتر الأنواع (الكل / دخول / Wi-Fi / كارت ...) جوه أي فولدر وكل العناصر والمفضلة.

## 2026-11-19 — v1.8.0
- Wi-Fi: «📷 مسح QR الشبكة» في المحرر (يملّى الاسم والباسورد والأمان) و«📶 اتصل بالشبكة» في شاشة العنصر (أندرويد 11+: نافذة النظام لحفظ الشبكة، أندرويد 10: اقتراح شبكة، وبديل: ينسخ الباسورد ويفتح إعدادات الواي فاي).

## 2026-11-19 — v1.7.2 + Windows 0.5.1
- «➕ فولدر جديد» في كل مكان فيه اختيار فولدر (محرر الموبايل + محرر ويندوز).

## 2026-11-19 — v1.7.1
- الموبايل: «➕ فولدر جديد» من جوه شاشة حفظ الحساب (الملء التلقائي) — بيتنشئ ويتختار ويتحفظ مع الحساب.

## 2026-11-10 — Windows 0.5.0 + Extension 0.8.0 (the PC app is the hub)
- الإضافة بتتكلم مع تطبيق الويندوز بس (اتشال الربط بالموبايل/QR/الاكتشاف منها).
- الويندوز: إنشاء خزنة جديدة، كل أنواع العناصر بحقولها، فولدرات، سلة (استرجاع/حذف نهائي، 30 يوم)، سجل مع استرجاع، مولّد باسورد، صحة الخزنة.
- الإعدادات: قفل تلقائي، مسح الحافظة، تغيير الماستر باسورد، نسخة احتياطية، استيراد/دمج ملف.
- الفحص عن التحديث بزرار بس (مفيش فحص تلقائي).

## 2026-11-10 — Windows 0.4.0 (in-app update: checks on start, downloads the MSI and installs)

## 2026-11-10 — v1.7.0 + Windows 0.3.0 (auto-sync, edit from PC, MSI)
- الموبيل: بعد كل حفظ بـ4 ثواني يبعت الخزنة للكمبيوتر المربوط ويسحب النسخة المدموجة ويدمجها (نفس قواعد الـmerge).
- الويندوز: إضافة/تعديل/حذف حسابات (عنوان، يوزر، باسورد، رابط، ملاحظات، TOTP، مفضّل، فولدر) وتتدمج مع الموبيل بالـmerge.
- الويندوز: زر «السماح في الجدار الناري» + ملف تثبيت MSI (غير موقّع → تحذير SmartScreen).

## 2026-11-09 — Extension 0.7.0 + Windows 0.2.0 (extension ↔ app link, auto-update)
- The Windows app serves its encrypted vault to the extension on `127.0.0.1:8767` (loopback only). Access is limited to the extension (no Origin + `Sec-Fetch-Site: none`, or the extension's origin) and to Host 127.0.0.1/localhost (anti DNS-rebinding); ordinary web pages get 403 (verified in real Chromium).
- The extension adopts that vault by itself: when the popup opens and every minute in the background. No pairing, no LAN discovery.
- Auto-update: the exe embeds the extension and unpacks it to `%LOCALAPPDATA%\K2Pass\extension`; the extension compares the version the app reports and calls `chrome.runtime.reload()` when the app's is newer (strictly newer only, so no reload loops). Install once with Load unpacked on that folder (the ⚡ page in the app shows the path and opens it).
- Stable extension ID (`key` in manifest): `oaajbmighjeafhmeigedfoegbfojjenb`. **The ID changed in this version, so re-load the extension once and its old stored data is gone.**
- Tests: 6 Rust (loopback access rules, extension id), 16 JS.

## 2026-11-09 — v1.6.2 + Windows 0.1.2 (two-way link: works even behind the PC firewall)
- The Windows firewall blocks *incoming* connections (phone → PC) but not outgoing ones, so a second path was added: the PC app scans its own /24 networks (fast TCP probe, native Rust) for the phone's server on 8765 and pulls the vault with the same HMAC protocol as the extension. Manual address box in the pairing screen.
- Phone: if pushing to the PC fails (unreachable), it keeps the pairing secret and automatically starts its server so the PC can pull. One QR, both directions.
- Tests: Rust client pull/scan against a fake phone.

## 2026-11-09 — v1.6.1 + Windows 0.1.1
- Fix "phone can't reach the computer": the PC QR used the alphabetically-first private IP, which on many PCs is a virtual adapter (WSL/VirtualBox/VPN). Now the default-route adapter comes first and the QR carries up to 3 addresses (`@ip:port,ip:port`); the phone tries each (2.5 s) and says which it tried.

## 2026-11-09 — v1.6.0 + Windows app 0.1 (phase A)
- New **K2Pass for Windows** (Tauri 2, `windows/`): opens the encrypted vault (same Argon2id/AES-GCM code as the extension), search, folders, copy user/password, live TOTP, auto-lock, import file. It **listens** on port 8766 (Rust, `windows/k2-lan`), shows a pairing QR `k2pair://<secret>@<ip>:<port>`; the phone scans it and **pushes** its encrypted vault (HMAC-signed, single-use nonce). Fixes the "extension can't be found" problem for good: the PC is now the listener.
- Phone 1.6.0: the existing scan button also understands the PC QR; "📤 ابعت الخزنة لتطبيق الكمبيوتر" re-sends later. `LanPushClient` + tests.
- CI: new workflow builds `K2Pass-Windows.exe` and publishes it to the `windows` pre-release (the Rust receiver tests run there too).
- Not yet: write/edit on PC, extension ↔ app link, extension auto-update, signed installer. Untested on a real Windows machine/phone (first run: allow the Windows Firewall prompt for private networks).

## 2026-11-08 — Extension v0.6.0 (smarter phone discovery)
- Pairing page first asks the browser for this computer's real LAN subnet (WebRTC local candidates; nothing leaves the PC) and scans it first, then the common home subnets, then — as an alternating slow pass — every 192.168.x.0/24 (covers odd routers such as 192.168.31.x). The status line says what it is doing.
- If the browser hides local IPs (mDNS), it silently falls back to the lists above. Manual IP entry still works.
- Tests: 15 (candidate parsing, wide sweep). WebRTC itself could not be verified in the cloud sandbox (no private LAN there).

## 2026-11-08 — Extension v0.5.1
- Logo now identical to the app's (padlock with a K, violet→cyan); the 0.4.1 shield is dropped so extension and app share one identity.

## 2026-11-08 — Extension v0.5.0
- In-page suggestions: focusing a login field on an https page (or localhost) shows the matching accounts in a small glass dropdown; click / Enter fills user + password. Only works while the vault is unlocked (5-min window), only in the top frame.
- Security: the page gets no passwords until you pick one; the background script takes the URL from the browser (not from the page), re-checks that the entry matches it, and refuses http pages. The popup ⚡ button still works anywhere.
- New permission scope: a content script on https pages. Tests: 13 (suggestions + credential release); verified end-to-end in real Chromium.

## 2026-11-08 — v1.5.3
- Fix: the QR scanner (extension pairing + TOTP) opened in landscape; the zxing activity is now overridden in the manifest to follow the phone's orientation.

## 2026-11-08 — Extension v0.4.1
- New logo: gradient tile with a shield + keyhole (16/48/128 px + logo.svg).

## 2026-11-08 — Extension v0.4.0 (new look, app unchanged)
- Popup + pairing page redesigned to match the app: glass-dark, IBM Plex Sans Arabic (bundled), SVG icons instead of emoji, hero cards for import/unlock, search with icon, step-by-step pairing with a live status pill, spinning sync icon, "ربط الموبايل" button on the first screen.
- No logic/protocol change; extension tests still pass.

## 2026-11-08 — v1.5.2 (duplicate-code cleanup, no behaviour change)
- Audit with jscpd (exact clones: only import blocks) + manual review. Removed the Tools-tab password generator (duplicate of the Generator tab); one `exportName()`; AuthActivity link/update prompts share `commitReplace()`; autofill service builds PendingIntents via one `authSender()`. The editor's inline generator is kept but uses the same `Gen` engine.
- Known remaining (intentional): the matching/TOTP/secret-field rules exist twice (Kotlin app and JS extension); parity is protected by shared test vectors, not shared code.

## 2026-11-08 — v1.5.1 (was mistakenly built as 1.5 twice) + extension v0.3: pair by scanning the computer's QR with the phone camera
- Extension (`sync.html`) shows a QR (`k2pair://<secret>`) on the computer; the phone scans it (Tools → "مزامنة مع إضافة المتصفح" → 📷). Because a browser cannot accept connections, the extension then discovers the phone on the LAN (port 8765, common private subnets, `discover()`), proving identity with the secret; manual `ip:port` fallback. The popup auto-pulls on open, has a 🔄 button, and re-discovers if the phone's IP changed.
- App: `LanSyncServer` (vault-core, plain `ServerSocket`) serves the vault exactly as stored (still encrypted). Auth: single-use nonce (30 s) + HMAC-SHA256(secret, "v|"+nonce), constant-time compare over all paired secrets (max 5 computers), 403 delay. Runs only while the app card is active (screen kept on); "إلغاء ربط كل الأجهزة" clears all secrets.
- Verified: Kotlin server tests (valid, replay, wrong secret, any-of-several secrets, missing auth, 404) + JS client/discovery tests + HMAC vector shared between Kotlin and JS + end-to-end in real Chromium (QR drawn on the page decodes to the pairing text → phone starts answering → extension finds it → vault pulled → unlock → list). NOT verified: the phone's camera scan, real Wi-Fi, Android server on a real device.
- Security note: the QR is a bearer secret for downloading the *encrypted* vault; the master password is never sent.

## 2026-11-08 — browser extension v0.1 (Chrome / Edge)
- New `extension/` (Manifest V3): import the exported encrypted vault, unlock with the master password (Argon2id via bundled hash-wasm, WebCrypto AES-GCM), search (incl. IP/notes/folders), folder filter, copy user/password/TOTP, fill login forms (⚡, on click only), 5-min auto-lock, matching to the current site first.
- Read-only for now; sync is manual (re-export from phone → replace file).
- CI runs `node --test extension/test/extension.test.mjs` and publishes `K2Pass-extension.zip` next to the APK in the `latest` release.
- Verified: 6 unit tests (incl. cross-check against a Python reference writer) + an end-to-end run in real headless Chromium (import → wrong password → unlock → list → TOTP → search by IP, no console errors). NOT yet tried with a real exported vault file or on real sites.

## 2026-11-08 — v1.4.1
- Updater retries GitHub 5xx / network errors up to 4 times with back-off (owner hit a transient 504 while downloading 1.4); read timeout 60 s. Integrity failures are never retried.

## 2026-11-08 — v1.4 (phase 2: usability)
- **QR scan for TOTP** ("📷 مسح QR" in the login editor; zxing-android-embedded, fully offline; new `CAMERA` permission, camera not required). Invalid QR → message.
- **Sorting** (name / last modified) in item lists and "بدون فولدر".
- **Clone item** button on the view screen (copies fields; clears favorite, TOTP, voice, history).
- **Password strength bar** under the password field in the editor.
- Empty vault shows an import-from-file button; section rows redesigned (tinted icon tile + count + chevron).
- Not done yet from phase 2: swipe actions, idle auto-lock, splitting `MainActivity.kt`, TalkBack audit (current null content descriptions are decorative icons with a text label next to them).
- Status: CI-build verified only — NEEDS TESTING on device.

## 2026-11-04 — v1.3 (phase-1 safety work)
- **Tests** (`vault-core/src/test`, run in CI before the APK build): RFC 6238 TOTP vectors (SHA-1/256/512), merge commutativity/idempotence/history cap/tombstones/tie-break, model JSON round trip + old-format load. Crypto round-trip tests are NOT possible on the JVM (Argon2 JNI) → need instrumented tests (still TODO).
- Editor: warns before leaving with unsaved changes (back button and "إلغاء").
- Vault: the open folder/section is kept when you open an item and come back.
- Backup reminder card on the vault root (never exported, or ≥14 days; "بعد أسبوع" snoozes).
- Master-password attempts: persistent back-off (3 free tries, then 10 s doubling to 15 min), survives app restarts.
- Search now covers notes, all URLs, folder names and non-secret fields (IP, host, SSID…).
- One generator engine (`Gen`) for the editor and the Generator tab.
- Not done on purpose: moving the signing key out of the public repo (see docs/SECURITY_ARCHITECTURE.md note) — it is already in git history, so removal alone gains nothing without rotating the key (which forces a reinstall).
- Status: CI-build verified only — NEEDS TESTING on device.

## 2026-11-04 — v1.2 (one account, many sites/apps)
- A login can match several URLs/apps: extra field `urls` (one per line, e.g. `androidapp://com.facebook.katana`). `Matcher` checks the main URL plus these. No vault-format change.
- Save prompt: if the credentials just entered (same username + password) already exist under another site/app, K2Pass offers "ربط بالحساب الموجود؟" instead of creating a duplicate.
- Status: CI-build verified only — NEEDS TESTING on device.

## 2026-11-04 — v1.1.1 (one-tap update)
- "تحقق وحدّث": one button checks, downloads, SHA-256-verifies and opens the Android installer (the final confirmation screen is enforced by Android and cannot be skipped). A separate "تثبيت" button appears only if the install-permission screen interrupted the flow.

## 2026-11-04 — v1.1 (read-only view, bulk folder ops, two copy buttons)
- Tapping an item opens a **read-only view** (copy + show/hide secrets, live TOTP, voice playback). Editing only through the "تعديل" button; back from edit returns to the view.
- Inside a folder: **"+ إضافة عناصر"** (multi-select picker, no-folder items first, search, select all) and **"إزالة عناصر"** (multi-select) — no more one-by-one.
- Item cards: separate **copy username** and **copy password** buttons (plus OTP).
- Status: CI-build verified only — NEEDS TESTING on device.

## 2026-11-04 — v1.0 (Bitwarden-style features, K2Pass look)
- New **Generator tab** (replaces the Home tab): Password (length slider, A-Z/a-z/0-9/symbols, avoid ambiguous), Passphrase (EFF Long wordlist bundled offline in `res/raw/wordlist.txt`, 3–10 words, separator, capitalize, number), Username (plus-addressed email, catch-all, random words). Digits blue / symbols pink, regenerate + copy, "create item with result". Options persist in a local prefs file (no secrets). Wordlist: EFF Long (CC BY 3.0).
- **Vault screen** now sectioned: health tiles, الأنواع (all / favorites / login / IT / notes / cards / identities / SSH / trash with counts), الفولدرات with counts, بدون فولدر list. Tapping a row opens that list (back button / system back returns). Search works across everything.
- New item type **SSH key** (host, private key, public key, fingerprint, passphrase).
- Home tab removed; favorites/recents are reachable via the sections.
- Status: CI-build verified only — NEEDS TESTING on device.

## 2026-11-04 — v0.9 (main folders replace filters)
- Removed the type-chip row and the category-chip row. One "📂 الفولدرات" button in the vault opens a dialog: الكل / المفضلة / المهملات + user folders (create, rename, delete, counts).
- Folder = vault entry `type="folder"` (title = name), so it is encrypted, synced, and persists while empty. Items use `category = "f:<folderId>"`. Deleting a folder keeps its items (moved to no folder). Folder entries are hidden from lists, stats, health and CSV export.
- Editor: "الفولدر" picker button (old fixed categories are no longer shown; old values are kept in data but ignored).
- v0.8 chip-based folders (`f:<name>`) are superseded; they will not show up as folders (items appear under "الكل").
- Status: CI-build verified only — NEEDS TESTING on device.

## 2026-11-03 — v0.8 (folders + settings tidy)
- Custom folders: "+ فولدر جديد" chip in the editor; folders appear as chips in the vault filter. Stored as `category = "f:<name>"` (no vault-format change). Limitation: a folder with no items disappears; no rename yet.
- Settings: master-password change is collapsed behind a button.
- Status: CI-build verified only — NEEDS TESTING on device.

## 2026-11-03 — v0.7 (voice notes)
- Secret notes can hold one voice recording (max 2 min, AAC mono 16 kHz/32 kbps, ~0.5 MB/min).
- Stored as Base64 in `Entry.extra["voice"]` — inside the encrypted vault, no vault-format change. History copies drop the audio to avoid bloat.
- New permission `RECORD_AUDIO` (asked on first recording). Temp plaintext files in cacheDir are deleted right after use.
- Status: CI-build verified only — NEEDS TESTING on device.

## 2026-11-03 — v0.6 (in-app update)
- Settings → Updates: "check for update" / download / install, from the public GitHub release `latest` (`Updater.kt`). Only runs when the user taps the button; verifies SHA-256 from the release notes; Android enforces same-signature on install.
- **Decision change (owner-approved 2026-11-03):** the app now declares `INTERNET` (updater only) and `REQUEST_INSTALL_PACKAGES`; cleartext traffic disabled. FileProvider added for the downloaded APK (cache dir).
- CI: stable signing key from GitHub secrets `K2_KEYSTORE_B64` + `K2_KEYSTORE_PASSWORD` (alias `k2pass`). Without them CI still builds but does **not** publish the release. Release notes now carry `versionCode`, `versionName`, `sha256`.
- **One-time migration:** builds before v0.6 were signed with a random per-build debug key, so they cannot be updated in place; the first v0.6 install requires uninstalling the old app (export the encrypted vault first and import it back).
- CI signing: keystore committed encrypted at `signing/k2pass.jks`, password from secret `K2_KEYSTORE_PASSWORD` (the base64 secret is optional).
- Repo `shawady6/K2Pass` is now public (observed 2026-11-03), so the updater needs no token.

## 2026-11-01 — v0.5.1
- Fix: text was black on the dark background (default content colour was lost when the root Surface was replaced by a gradient Box).

## 2026-11-01 — v0.5 (full visual redesign, requested by the owner)
- **New logo (option B):** padlock with a K keyhole, violet→cyan gradient on a dark tile; new adaptive launcher icon and in-app mark. Supersedes the "keep the logo unchanged" rule.
- "Glass dark" design system (dark only): midnight gradient background, translucent bordered `GlassCard`s, brand gradient, rounded shapes, floating bottom bar with gradient Add button, hero card on Home.
- One vector icon set (`K2Icons.kt`) replaces all emoji; per-type icon tiles; IBM Plex Sans Arabic (SIL OFL) bundled as the app font.
- Status/navigation bar icons set for a dark UI. No change to crypto, storage or vault format.
- Not device-tested.

## 2026-11-01 — v0.4.1 (visual polish)
- Fixed square-looking text fields (Material `extraSmall` shape was the 4 dp default): all shapes now rounded (14/14/18/24/28 dp).
- One soft text-field style everywhere (`k2FieldColors`), bordered rounded cards, rounded bottom bar with a pill highlight on the active tab, launcher background colour aligned with the in-app logo box (#10152B). Logo drawable unchanged.

## 2026-11-01 — v0.4
- Navigation: bottom bar Home / Vault / Tools / Settings with a central "+" Add button (type picker dialog). Home shows security summary, favorites, recent items. Tools holds the standalone password generator, TOTP codes, health report, import/export and manual sync (moved out of Settings).
- IT Vault item types: device, server, router/MikroTik, switch, firewall, Active Directory, Wi-Fi (`EntryTypes.kt`). Type-specific data stored in `Entry.extra` (host, mgmt, vendor, model, location, related, domain, ssid, security). **No vault format or schema change** (new `type` strings + `extra` keys only).
- Health report now covers every item that has a password (IT devices, Wi-Fi included). Vault filter "IT".
- Logo, crypto and storage untouched.

## 2026-11-01 — Theme refresh (commit 99c014b, by the project owner)
- `Theme.kt`: new midnight-violet / cyan colour palette. Logo drawable unchanged.

## 2026-11-01 — v0.3 (commit 0cf3377)
- Item types: login, secure note, card, identity (card/identity data in `Entry.extra`).
- Favorites, trash with 30-day purge and restore, per-item history viewer with restore.
- TOTP (`Totp.kt`), live code with countdown, copy after autofill.
- Autofill: "save to K2Pass?" via SaveInfo/`onSaveRequest`, update-password prompt, per-domain/app block list.
- PIN unlock (`PinStore.kt`: Argon2id + Android Keystore wrap, 5 attempts).
- Settings: auto-lock timeout, clipboard-clear time, screenshot blocking, TOTP copy toggle.
- Vault health report (weak / reused / old), import (Bitwarden JSON, 4 CSV flavours), plain CSV export behind master-password confirmation.
- Show/hide eye icon on secret fields. New launcher icon / logo.
- Vault JSON schema extended additively (new optional keys); `FORMAT_VERSION` still 1. `VaultCrypto.deriveKey` made public.

## 2026-10-31 — v0.2 (commit 14457c2)
- K2Pass identity (name, theme, icon), 9 categories, smarter autofill field detection, "add account" page when no match, confirm-password field fill.

## 2026-10-31 — v0.1.1 (commit c0ce75a)
- minSdk lowered 30 → 29 (Android 10); biometric Keystore key parameters handled for API 29.

## 2026-10-31 — CI (commit 0eeba62)
- Workflow publishes the debug APK as the `latest` pre-release.

## 2026-10-31 — v0.1 (commit 1e5fa4b)
- Initial Android app + `vault-core`: master password, Argon2id/AES-GCM envelope, biometric unlock, autofill service, manual merge-sync, GitHub Actions APK build.

## Android 1.10.2 / Windows 0.6.1
- Rolled back 1.12.0 and Windows 0.7.0 on main (kept on branch feat/1.12.0-review for a file-by-file review). versionCode 39 so it installs over 1.12.0 without uninstalling.

## Android 1.11.0 / Windows 0.7.0 — sync v2
- /v answers are signed (X-K2-Mac) on both sides; unsigned answers are refused.
- New: PC pushes its merged vault to the phone (POST /push on the phone; 409 when the phone vault is locked). Windows pulls, merges, pushes back: two-way exchange, newest edit per entry wins.
- Update both apps together.

## Android 1.11.1 / Windows 0.7.1
- Windows syncs continuously while open (pull, merge, push back every 15 s) + "sync now" button; sends back after the phone pushes.
- Phone waits 1.5 s before pulling the PC copy back after a push (PC needs time to merge).

## Android 1.12.0 / Windows 0.8.0 — find each other, pick the direction
- Both sides search the Wi-Fi for each other and show "found / not found".
- You choose: phone->PC, PC->phone, or both (newest edit per entry wins). Windows: sync button menu; phone: buttons on the sync screen.
- PC keeps its receiver on while paired; the phone serves as soon as the sync screen opens when paired. Auto sync on the PC is optional (off by default).

## Android 1.12.1 / Windows 0.8.1 — pull-pull exchange
- Each side also PULLS the other (phone every 10 s while the sync screen is open, PC every 15 s while open, auto on by default); only newer entries are merged, the rest is discarded. Works with outgoing connections only.

## Windows 0.8.2
- Sync menu restyled with the app menu style (buttons were unreadable).

## Android 1.13.0 / Windows 0.9.0 — phone leads the exchange
- Phone exchanges with the PC (push, then pull the merged copy) on app resume, every 45 s while in front, and after each save; rescans the Wi-Fi when the PC moved.
- PC learns the phone address from the phone connection itself; new diagnostics button in the sync menu.

## Android 1.13.1 — UI
- Lock screen redesigned (glow logo, glass card, big biometric button, Enter submits, clear error box); autofill unlock shows which site.
- Tools screen rebuilt with tappable rows (ToolRow); back button steps out of folders and tabs first.

## Android 1.13.2 — UI polish
- Settings: rows with hints and whole-row switches, status line for autofill, strength bar when changing the master password.
- First-run setup screen matches the lock screen (glow logo, glass card, strength bar, live confirm check).

## Android 1.13.3 — UI polish 2
- Generator: bigger result with strength bar, New/Copy buttons, equal-width mode chips, switch rows.
- Item view: larger header, icon buttons instead of emoji, tap any field to copy.
- Health report: score hero (percent + verdict).
- Decorative emoji removed from labels and buttons across the app.

## Android 1.13.4
- Editor: bigger heading, boxed error, full-size Save/Cancel buttons; all text fields share one corner radius.
- Wording unified to the app dialect (Egyptian) in error/empty messages.

## Android 1.13.5
- Adding an item while a folder is open puts it in that folder; clearer empty-folder message.
