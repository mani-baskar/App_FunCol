# FunCol — Complete QA & Two-Device Home Wi-Fi Test Case Document

**App:** FunCol (Offline-first Android Function Ledger)  
**Target Environment:** 2 Android phones connected to the same Home Wi-Fi (or Phone 1 Hotspot)  
**Test Accounts:**
- **Demo Account:** User ID `admin` / Password `admin`
- **Temporary Accounts:** Created via **Register** (e.g., `owner1`, `counterB`, `planner1`)

---

## 0. Pre-Test Setup Checklist

| Item | Requirement |
|---|---|
| **Phone 1 (Owner)** | Install FunCol APK, connect to Home Wi-Fi |
| **Phone 2 (Helper / Counter B)** | Install FunCol APK, connect to the **same** Home Wi-Fi |
| **Network Mode** | Test offline flows in **Airplane Mode** first; enable **Wi-Fi only** (no mobile data needed) for Suite E |
| **Optional Hardware** | Paired 58 mm Bluetooth Classic (SPP) thermal printer + Android Offline Tamil/English Speech Pack |

---

## Suite A — Entry, Login, Registration & Session Lifecycle

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-01** | Cold start & zero permissions at launch | Install fresh APK. Turn on **Airplane Mode**. Open FunCol. | Opens directly to **Login** screen. No Contacts, Bluetooth, Location, Storage, or Microphone permission popups appear. | [ ] |
| **TC-02** | Invalid credentials handling | On Login, enter `wrong` / `1234` and tap **Log in**. | Stays on Login screen and displays an inline error banner. | [ ] |
| **TC-03** | Demo login (`admin` / `admin`) | Enter `admin` / `admin`, test the password visibility eye toggle, tap **Log in**. | Enters Home screen with **"Shared test workspace · Demo only"** banner and **Family member / Event manager** switcher chips. | [ ] |
| **TC-04** | Temporary Registration validations | Sign out → Tap **Register**. Try: (a) User ID `admin`, (b) blank fields, (c) mismatched passwords, (d) valid ID `mani1` + Display Name `Mani` + password `1234` + `Event manager`. | (a), (b), (c) rejected with inline errors. (d) logs in immediately as `Mani · Event manager`. | [ ] |
| **TC-05** | Rotation, external app switch & Recents removal | While logged in as `mani1`, rotate phone, press Home and reopen app, open Dialer from a phone icon and return. Then **swipe FunCol away from Android Recents** and reopen. | Rotation, Home switch, and Dialer return keep the active session. After removing from Recents, **Login screen appears again**, `mani1` no longer logs in (temporary memory-only credentials), while any **saved events/gifts persist** in Room DB. | [ ] |

---

## Suite B — Home Screen, Demo Activation & Event Creation

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-06** | Public Home screen privacy | Log in as `admin` / `admin`. Inspect Home cards under **My events**, **Joined**, and **Explore demo**. | Shows role badge (`Owner` / `Counter`), Event ID, date, venue, and last transfer time. **No monetary amounts are exposed** on Home cards. **Join by ID** button is clearly visible. | [ ] |
| **TC-07** | Demo Payment screen & Back cancel | Tap **Create event**. Observe **Event activation** screen. Press **Back**. | Displays selected profile, **"One event"**, **"Demo only · no money will be collected"**, and bottom **OK** button (no card inputs or gateway). Pressing Back cancels with no event created. | [ ] |
| **TC-08** | Resumable single draft entitlement | Tap **Create event** → tap **OK** → go Back to Home without saving → tap **Create event** → tap **OK** again → fill event form (`Trichy Muhurtham`, `Wedding`, `18 Dec 2026`, venue, budget `50000`) → tap **Save & open event**. | Reuses the single resumable local draft cleanly. Creates exactly **one** event with human ID format `FC-XXXX-XXXX` and Station `A`. | [ ] |
| **TC-09** | Event Created actions & profile dashboards | On **Event ready** screen, tap **Copy ID**, then **Open event**. Repeat creation after switching demo profile to **Event manager**. | Family event opens with **Overview / Gifts / Expenses / People / More**. Planner event opens with **Overview / Client / Vendors / Tasks / More**. Reopening either never asks for activation again. | [ ] |

---

## Suite C — Fast Gift Desk, Mixed Gifts, Corrections & Dictation

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-10** | Quick gift entry & post-save reset | Open an event → **Gifts**. Tap quick chip `₹1001`, type Guest Name `Senthil`, Town `Trichy`, tap **Save only**. | Saves as `A-0001`. Guest name, amount, and payment overrides clear automatically for the next guest; `Trichy` appears in **Recent towns** chips. | [ ] |
| **TC-11** | Mixed gift under one receipt | Enter Guest `Lakshmi`, Cash `₹501` (Confirmed), tap **Add Gold / Silver / Article**, add `Gold 2 g`, then tap **Add Gold / Silver / Article** again and add `Article: Silver Lamp (Qty 1, Est ₹2000)`. Tap **Save only**. | Saved under **one** receipt (`A-0002`). Overview monetary total increases by **₹501 only**; `2 g Gold` and `1 item Article` appear separately outside cash totals. | [ ] |
| **TC-12** | Pending & Returned payment status | Record `₹2,001` UPI with status **Pending** and reference `UPI998877`. Check **Overview**. | Confirmed monetary gifts do **not** include ₹2,001; it appears separately under **Pending transfers**. | [ ] |
| **TC-13** | Duplicate warning & genuine second gift | Enter the exact same guest (`Senthil`, `Trichy`, `₹1001`) within 10 minutes (or reuse reference `UPI998877`). Tap **Save only**. | Duplicate warning dialog pops up with **Review** and **Save separately**. Tapping **Save separately** allows the genuine second entry without blocking. | [ ] |
| **TC-14** | Reversal & replacement correction | On `A-0001`, tap **Correct**. Enter reason `"Wrong amount"`, change amount to `₹2001`, tap **Post correction**. | `A-0001` stays visible marked **REVERSED** (never silently deleted). A linked replacement receipt (e.g., `A-0004`) is created for `₹2,001`, and Overview totals reflect only `₹2,001`. | [ ] |
| **TC-15** | Private on-screen serial & COPY reprint | Tap **Serial** on any gift card. Then tap **Copy** on the same gift card. | **Serial** displays large receipt number only (no name or amount). **Copy** queues a reprint marked `(COPY)` in Print Studio without changing financial totals. | [ ] |
| **TC-16** | On-device speech dictation (Tamil/English) | Tap **Speak** on Gift Desk. First test denying microphone permission; then test granting it and speaking `"திருச்சி ரவி ஆயிரத்து ஒன்று"` (or check with offline speech pack missing). | Mic permission is requested **only on tap**. If denied or offline pack is unavailable, shows honest offline message with **no online audio fallback** and manual keyboard works uninterrupted. When recognized, populates Town/Name/Amount with words confirmation (`One thousand and one rupees`) and waits for human tap on **Save**. | [ ] |

---

## Suite D — Section 6 Accounting Engine Verification (Explore Demo)

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-17** | Family worked example accuracy | On Home → **Explore demo** → open **Kavya & Arjun Wedding (Demo)** → check **Overview**. | Verify exact numbers:<br>• Confirmed monetary gifts = **₹1,502** (`₹1,001` cash + `₹501` confirmed UPI)<br>• Pending transfers = **₹2,001** (excluded)<br>• Gold = **2 g**<br>• Station A expected cash = **₹201** (`₹1,001 − ₹800` handover)<br>• Station A variance = **Short ₹1** (`₹200` counted vs `₹201` expected)<br>• Family net cash flow = **−₹8,498** (`₹1,502 − ₹10,000` planner payment) | [ ] |
| **TC-18** | Planner worked example accuracy | On Home → **Explore demo** → open **Kavya Wedding Contract (Planner Demo)** → check **Overview**, **Client**, and **Vendors**. | Verify exact numbers:<br>• Agreed fee `₹60,000` + Extras `₹5,000` − Advance `₹10,000` → Client Due = **₹55,000**<br>• Catering bill `₹12,000` − Paid `₹7,000` → Vendor Payable = **₹5,000**<br>• Project cash flow = **₹3,000** (`₹10,000 − ₹7,000`) | [ ] |
| **TC-19** | Amount masking & screen privacy | Tap the **Eye icon** on the hero card. Go to **More → Privacy mode** and toggle ON. | Eye icon masks all totals as `₹ ••••`. Turning on Privacy mode sets `FLAG_SECURE` (blocks screenshots and blanks app preview in Recents). | [ ] |

---

## Suite E — Two-Device Home Wi-Fi Pairing, Sync & Role Security

> Connect **Phone 1 (Owner)** and **Phone 2 (Counter B)** to the same Home Wi-Fi.

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-20** | Invalid / non-existent Event ID rejection | On **Phone 2**, tap **Join by ID**, enter a random ID `FC-ZZZZ-9999` without an active Owner, tap **Request to join on Wi-Fi**. | Rejected with clear message that no active Owner phone was found. Never fabricates an event. | [ ] |
| **TC-21** | Live Wi-Fi pairing & Owner approval | 1. **Phone 1**: Open your created event → **More → Team & Wi-Fi Sync** → Select **Counter**, Station `B` → Tap **Generate Wi-Fi Invite**. Note Event ID, `IP:Port`, and 6-digit Verification Code (keep screen open).<br>2. **Phone 2**: Tap **Join by ID**. Tap the discovered peer (or type Event ID + Owner `IP:Port`) + enter the 6-digit code → Tap **Request to join on Wi-Fi**.<br>3. **Phone 1**: Verify code matches and tap **Approve**. | Phone 2 joins immediately, saves the event under **Joined** with role `Counter B`, and opens directly to Station `B` Counter view. | [ ] |
| **TC-22** | Single-use invite replay protection | On **Phone 2** (or a 3rd attempt), try joining again using the **same** invite code/token that was already approved in TC-21. | Owner rejects immediately with **"Invitation already used (replay rejected)"**. | [ ] |
| **TC-23** | Counter role permission isolation | On **Phone 2 (Counter B)**, inspect bottom tabs and **More** menu. | Sees **Counter** and **More** only. Cannot see Station `A` gifts, overall event totals, Expenses, Close/Reports, PDF/CSV export, or Backup. | [ ] |
| **TC-24** | Offline recording on Phone 2 | Turn **Wi-Fi OFF** (Airplane mode) on **Phone 2**. Record 5 gifts on Station `B`. | Saves instantaneously offline as `B-0001` through `B-0005` with status **Waiting to send**. | [ ] |
| **TC-25** | Reconnect Wi-Fi & deduplicated sync | 1. On **Phone 1**, ensure **More → Team & Wi-Fi Sync** shows **LIVE** (tap **Receive Sync** if stopped).<br>2. Turn **Wi-Fi ON** on **Phone 2**, verify Owner `IP:Port` if changed, and tap **Sync (5)**.<br>3. Tap **Sync** a second time. | All 5 entries transfer to Phone 1 with exact `B-0001`..`B-0005` serials. Phone 2 badges flip to **Received by owner**. Tapping Sync again creates **zero duplicates** (`All entries are already acknowledged`). Phone 1 Overview includes both Station `A` and Station `B`. | [ ] |
| **TC-26** | Revoke offline helper & quarantine late entries | 1. On **Phone 1** (**Team & Wi-Fi Sync**), tap **Revoke** icon next to `Counter B`.<br>2. On **Phone 2**, record a new entry `B-0006` and tap **Sync**. | Phone 1 does **not** silently post `B-0006` to totals and does **not** drop it — it appears under **Quarantined entries · Needs review** on Phone 1 with **Accept / Reject** buttons. Test tapping **Accept** (adds to ledger) or **Reject** (marks reversed). | [ ] |
| **TC-27** | Offline encrypted helper package (`.funcolpkg`) | On **Phone 2** (**More → Team & Wi-Fi Sync**), record an entry while offline, enter passphrase, tap **Export encrypted change package (.funcolpkg)**, share file to Phone 1, and import on Phone 1 via **Import .funcolpkg file**. | Decrypted and merged on Phone 1 with deduplication and quarantine rules intact, without needing live Wi-Fi pairing. | [ ] |

---

## Suite F — People, Contacts, Expenses & Private Given/Received

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-28** | Tap-to-call (`ACTION_DIAL`) | Tap the green **Call icon** next to any phone number in Gifts, People, Expenses, Client, or Vendors. | Opens Android Dialer pre-filled with the number (user confirms call). Does not auto-dial. | [ ] |
| **TC-29** | Pick Contact & Save to Phone | Open **People** → tap **Pick contact** → choose a phone contact. Then tap **Save to phone** icon on a manually created guest. | Imports selected contact name & number without needing full address-book permission. **Save to phone** opens system Contacts insert screen pre-filled. | [ ] |
| **TC-30** | Expenses budget tracking & invoice photo | Open **Expenses** → tap **Add expense**, enter Category `Decor`, Booked `₹15,000`, Paid `₹5,000`, tap **Attach invoice photo**, select image via Photo Picker, Save. | Progress bar updates; shows `Due ₹10,000`, Overview `Unpaid commitments` increases by `₹10,000`, and no broad storage permission is requested. | [ ] |
| **TC-31** | Private Given & Received history | On Family **Home**, tap **Given & received** → add a `GIVEN` record (`₹1,001`, reminder `Jan 2027`). | Saved privately to family custodian ledger; never shown in shared counter autocomplete. | [ ] |

---

## Suite G — 58 mm Thermal Print Studio & Bluetooth Queue

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-32** | Template switching & 384-dot monochrome preview | Open **More → Print studio**. Switch between **Serial only**, **Keepsake**, and **Acknowledgement**. Attach a couple photo via **Pick couple portrait**. | Live 58 mm (384-dot) monochrome paper preview updates instantly. Keepsake hides amount by default; Tamil wish renders cleanly with zero clipped characters. | [ ] |
| **TC-33** | Dithering comparison & calibration strip | Switch between **Threshold**, **Ordered 4×4**, **Floyd–Steinberg**, and **Atkinson (Portrait)** and adjust Brightness/Contrast/Threshold sliders. Toggle **Calibration strip**. | Live bitmap reflects each dither pattern accurately. Calibration strip displays `10%`, `25%`, `50%`, `75%` blocks, 1px/2px/3px lines, and highlight gradient. | [ ] |
| **TC-34** | Save & Print without a paired printer | Leave Bluetooth OFF / no printer paired. Go to **Gifts** and tap **Save & print** on a new entry. | Gift saves to Room immediately without blocking. Job appears in **Print studio → Print Queue** as `QUEUED` / `FAILED` with clear guidance. | [ ] |
| **TC-35** | Real 58 mm Bluetooth printer test (Hardware) | Pair a 58 mm BT thermal printer in Android Bluetooth settings. In **Print studio**, tap **Find paired Bluetooth printers** (grant BT permission on tap), tap **Use**, print a slip and **Test calibration**. Power off printer mid-print to test fault handling. | Prints crisp Tamil & English receipt + calibration strip. Mid-print disconnect marks job `OUTCOME_UNKNOWN` with warning to inspect paper before retrying. | [ ] |

---

## Suite H — Bilingual English / தமிழ் & Terminology

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-36** | Instant offline language & gift term switch | Turn on **Airplane Mode**. Open **Language & term** (from Home or More). Select **தமிழ் (Tamil)** and **Moi / மொய்**. Navigate across Home, Overview, Gifts, Expenses, People. | Entire UI switches to Tamil immediately offline (`மொய்`, `செலவுகள்`, `நபர்கள்`, `சேமி & அச்சிடு`) with zero label clipping. Previously entered English/Tamil guest names stay intact in their original script. | [ ] |
| **TC-37** | Three readiness checks | Inspect **Readiness Checks** card in **Language & term**. | Separately reports status for: (1) UI translation, (2) On-device speech dictation, and (3) 58 mm Tamil print font. | [ ] |

---

## Suite I — Cash Reconciliation, Reports, Close/Reopen & Encrypted Backup

| ID | Test Case | Steps | Expected Result | Status |
|---|---|---|---|---|
| **TC-38** | Freeze intake & cash count reconciliation | On Owner phone → **More → Close event & reports**. Toggle **1. Freeze counter intake** ON. Record a **Cash handover** (`₹500` to owner). Enter notes in **3. Physical denomination count** (`₹500`, `₹200`, `₹100`...) and tap **Save physical count**. | Gift Desk prevents new entries while frozen. Live variance shows `Exact`, `Short`, or `Over` accurately and saves to Room. | [ ] |
| **TC-39** | Owner PDF & UTF-8 CSV export | In **4. Owner Reports**, export **PDF** and **CSV** with **Include unredacted phone numbers** OFF, then ON. Include a test guest named `=SUM(A1:A5)` before exporting CSV. | Both files generate and open Android Sharesheet. PDF shows `PROVISIONAL` (before close) or `FINAL` (after close) + `v1`. CSV redacts phones (`••••••1122`) when OFF, renders Tamil cleanly (UTF-8 BOM), and escapes `=SUM(A1:A5)` as `'=SUM(A1:A5)`. | [ ] |
| **TC-40** | Close read-only & Reopen with reason | Tap **Close event read-only**. Verify Gift Desk is read-only while Search & COPY reprints still work. Tap **Reopen event with reason**, enter `"Missed late uncle gift"`, confirm. | Event reopens cleanly, report version increments (`v1 → v2`), audit trail logs reason, and **no second fee/activation** is triggered. | [ ] |
| **TC-41** | Encrypted Backup creation (`.funcolbak`) | Go to **More → Backup & restore**. Select your event, enter passphrase `Trichy2026` + confirm, tap **Export encrypted .funcolbak** and save to Downloads/Files. | Creates AES-256-GCM encrypted `.funcolbak` file and updates **Last verified backup** timestamp. Drive card honestly shows offline-only pilot status. | [ ] |
| **TC-42** | Wrong passphrase / corrupted archive safety | In **Verify & Restore Archive**, enter wrong passphrase `WrongPass1`, select the `.funcolbak` file. | Fails cleanly with verification error; **existing live event data remains untouched**. | [ ] |
| **TC-43** | Valid restore integrity (no doubling) | Enter correct passphrase `Trichy2026`, select `.funcolbak` file → inspect preview dialog (event name, gift count, expense count) → tap **Apply restore**. | Restores atomically. Gift counts and rupee totals match the backup **exactly** (never doubled onto existing entries). | [ ] |

---

## Automated Tests Already Verified in Build
The following automated JVM & Robolectric tests already pass via `./gradlew :app:testDebugUnitTest`:
- `FunColDomainUnitTest`: Section 6 Family & Planner exact math (`T09`), Login/Register/Task-removal session rules (`T01`/`T02`), Tamil spoken utterance parser (`T10`), Indian currency formatting, check-character Event IDs, and CSV formula escaping.
- `FunColRepositoryRobolectricTest`: Single resumable draft consumption (`T03`), Role permission denial in Repository (`T06`), 100 synced entries from two counters resent twice with zero duplicates (`T07`), Revoked helper quarantine (`T08`), AES-256-GCM encrypted backup/wrong-key rejection/non-doubling restore (`T14`), and Idempotent submission + reversal/replacement audit (`T15`).
