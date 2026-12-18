# FunCol | Android product proposal and build specification

**DnA Techy Solutions · India · 18 December 2026 · v1.0**  
**Working name** FunCol, from Function Collection. **Store descriptor** Gifts, expenses & event accounts. **Promise** Record each gift once. Know who holds the cash. Give the family a complete record.

## 1. Product decision

Build a native Android companion for Indian family functions, sold with a 2-inch portable thermal printer and usable without one. At the entrance, an operator should record a gift and hand over a personal thank-you slip without waiting for connectivity. After the event, the family should see what came in, what it spent, who to call and whether every counter handed over the expected cash. A professional planner should see client advances, vendor dues and settlement separately.

Keep FunCol as the working brand because it is short and already tied to the brief. Test “Function Ledger” as a descriptive alternative before committing to a national brand. No trademark or store-name clearance is implied. Use “Gifts received” in English with selectable local terms such as Moi or Shagun. Guests never need an account.

**Decisions for the first build**

- Free registration, sample exploration and joining. The profile selected at registration determines the proposed one-time creation fee for each new event. Family and manager prices are independently configurable and unset. No subscription or second charge for adding entries, helpers, photos, printing, backup or reopening an existing event.
- The wording about manager registration could also mean a separate onboarding fee. Leave that disabled pending a business decision. Never charge both silently. A family can invite a manager into its existing event for free.
- Android first, Kotlin and Jetpack Compose [7]. No Firebase, Firestore, Realtime Database, Firebase Auth, Storage, Analytics, Crashlytics, remote config, FCM, Google Services Gradle plugin, hosted application database or runtime Gemini dependency. No service-account keys. Inspect transitive dependencies too.
- Core operations work on the first launch in airplane mode with no Google account. Optional Drive, OS speech packs and a future real purchase each have separate availability states. A real online purchase cannot be promised offline. Pre-activate before reaching the venue.
- English is built in. Enable one additional regional language at a time. Deliver Tamil first for field testing in Trichy, then validate Hindi before broader release. Additional packs follow native review. This is a rollout proposal, not a two-language limit on the architecture.
- One authoritative owner device per event. Use local pairing for nearby phones. A short event ID alone cannot discover an unrelated phone across India without a directory or an exchanged invitation. Drive is for recovery. It never coordinates concurrent edits.

## 2. What the market already offers

Desk research from public product pages and store descriptions, checked 18 December 2026. These are vendor claims, not independent performance tests. No ranking by installs or inference that an unlisted feature is absent.

| Product | Published capability | Decision for FunCol |
|---|---|---|
| Moi Gift [1] | Offline Tamil and English entry, quick sums, gold and articles, field microphones, given-gift history, exports and Drive backup | Match fast repeat entry. Keep weight and cash separate. Offer a private family history. |
| MoiMoney [2] | Event QR, guest details, location and contribution lookup | Separate a guest reference from a staff invitation. A printed code confers no access. |
| LetzBill Moi [3] | Printed and digital slips, multiple functions, reports by place and payment method, online multi-device plan | Put report filters and last counter contact time side by side. |
| OorBiz eMoi [4] | Offline counter, Tamil and English speech, 58 mm Bluetooth receipts, guest QR and ledger handover | Treat thermal printing as a baseline. Add privacy presets, reusable photo layouts and cash handover evidence. |
| Eventzloop [5] | Client advances, balances, vendor assignments, payment screenshot review and scoped team roles | Give planners a dedicated settlement view. Never interpret a screenshot as verified money. |
| Thermer [6] | Custom Bluetooth slips with text, images, QR, tables and multilingual output | Offer an original, constrained editor with three ready-to-print layouts and calibration. Avoid requiring another print app. |

**Commercial context.** eMoi advertises a starting price of ₹1,000 and LetzBill lists ₹5,500 for an online plan [3,4]. The pages do not establish comparable per-event terms or matching printer bundles. Do not hardcode either amount. Pilot the hardware price separately from activation. Compare a family buying one event with a planner running several events per month. Record setup time, paper per 100 slips, support time, willingness to pay and repeat use before setting prices.

**Priority order.** First protect the money and reduce queue time. Next ensure reliable printed keepsakes and private handover. Then add history and planning conveniences. Defer public guest websites, shared cloud galleries, marketplace bookings, paid AI and social feeds. They add hosting or steps to a counter that must remain fast.

## 3. Screens and exact first-run behaviour

### Entry and access

1. Cold start always opens Login. Show User ID, Password, visibility toggle, Log in, then Register below it. Do not ask for Contacts, Drive, Bluetooth or microphone permissions at launch.
2. Demo credentials are **admin / admin**. Invalid credentials stay on Login with an inline error. The demo opens a local family workspace with a switch to a planner sample. This account has no global privileges. Keep sample data clearly labelled and separate from real ledgers.
3. Register asks for a new ID, display name, password, confirmation and either **Family member** or **Event manager**. Reserve admin, trim IDs, reject blanks and duplicates. Enter immediately on success. Keep temporary credentials in process memory only. No OTP, network call, permanent account or remembered password in this prototype.
4. Home or a brief switch to camera, dialer, contact picker or Drive consent should return to the same task. Rotation keeps the draft. Removing the task from Recents, signing out, force-stopping or starting a fresh task requires Login again. Bind the session to the current task and process. Never depend solely on a task-removed callback. Block protected deep links and restored navigation until authenticated.
5. Only credentials and session are temporary. Save committed entries immediately. For the demo, all temporary IDs work in an explicitly labelled **shared test workspace** on this installation. On re-registration, show existing test events through that workspace, never claim ID ownership proof. Separate device keys enforce paired roles. Do not enter real customer records in this demo. Before field use replace this with durable isolated local identities, secure unlock and tested recovery. Remove demo bypasses from release builds.

### Home and creation

- Show **My events**, **Joined**, **Explore demo** and a visible **Join by ID**. A blank home explains the first action. Mark cards Owner, Manager or Counter with date, venue, last transfer and pending count. Hide amounts on the public-facing screen.
- Tap **Create event** → **Payment**. Show selected profile, “One event”, “Demo only · no money will be collected” and a bottom **OK** button. Back cancels. No gateway, card fields, payment animation or dummy payment-success claim. Keep event fields hidden until OK.
- OK creates one resumable local draft entitlement. Repeated taps reuse it. Next ask for event name, type and date, with optional venue, session, host names, sides, client, budget, photo and receipt language. Support weddings, receptions, birthdays, ear piercing, housewarmings, naming ceremonies and Other. Allow multiple sessions inside the same event.
- Save event, owner membership, initial counter and consumption of that draft in one local transaction. Assign a random internal UUID and human-readable ID such as FC-7K4M-92QP with a check character in production. Show Copy ID, Show invite QR and Open event. Cancelling before save leaves no paid event. Resume an unfinished draft without a second charge.
- Real release design [14] requires distribution-specific purchase review, durable identity and reliable one-purchase-to-one-event verification. Keep payment behind an interface. A strictly local demo cannot prevent entitlement reuse after reinstall. If a verification service is later approved, isolate purchase metadata from guest and event content. No such service in this build.

### Event workspace

| Screen | Primary content | Main action |
|---|---|---|
| Family overview | Gifts received, expenses paid, unpaid commitments, cash awaiting handover, last backup | Add gift |
| Planner overview | Client, agreed fee, advances, vendor bills, outstanding balances, next task | Record payment |
| Counter | Name, town, amount, type, payment mode, last saved serial, queue status | Save & print |
| People | Guest, household, client, vendor, helper, phone and permitted history | Find or add |
| Expenses | Budget versus booked versus paid, category, vendor, invoice photo and due date | Add expense |
| Team | Owner, assigned roles, station codes, pending changes and last acknowledgement | Pair device |
| Print studio | Templates, image effects, language, paper preview and saved printer profile | Test print |
| Close event | Unsent records, unresolved changes, denomination count, handover and reports | Review differences |

Use four bottom destinations per profile. Family gets Overview, Gifts, Expenses and People. Planner gets Overview, Client, Vendors and Tasks. Put Team, Reports, Print studio and Backup in More. Counter helpers see only their station. Keep one primary action in thumb reach, 48 dp touch targets, large numeric keys, readable contrast and text labels with icons. Support large fonts, TalkBack and a screen privacy toggle. Use warm ivory, deep teal and a small marigold accent. Test long regional labels without clipping.

## 4. Roles, event ID and multiple counters

Profile chooses the default home and fee. **Permission comes from membership in the selected event.** The same person can own one event and only collect at another. Enforce scope in queries, commands, transfer payloads and exports as well as navigation.

| Capability | Owner | Invited manager | Counter joiner | Viewer |
|---|---|---|---|---|
| Add gift | Yes | Only if assigned a counter | Own station | No |
| View guest money | All | Hidden by default | Own recent entries only | Approved summary only |
| Change saved gift | Reverse and replace | Request if assigned | Request on own entry | No |
| Print | Any permitted slip | Assigned slips | Own slips, reprints marked | No |
| Client and vendor accounts | Event scope | Assigned work only | No | No |
| Invite, revoke, close, export or restore | Yes | No | No | No |
| Personal family history | Family custodian only | No | No | No |

A manager who creates an event owns its operations. Keep private family gifting disabled until the family elects to use it. For strong privacy, let the family own the gift ledger on its device and share an agreed settlement report with the planner. A device owner with the full database cannot be promised cryptographic secrecy from themselves. Provide a scoped family handover archive that excludes planner margins, unrelated clients and staff credentials.

### Pair without a hosted registry

1. Owner opens Team → Invite, selects role and station, and starts a local session on the same trusted Wi-Fi or phone hotspot. Show event ID and a short-lived single-use QR with local endpoint, owner key fingerprint and random invitation secret. Keep the owner screen active during pairing. No financial data in QR.
2. Joiner opens Join, types the event ID or scans the QR. For manual entry, find the advertising owner on the local network, compare a short verification code on both screens and require owner approval. Display the event name and role before accepting. If discovery fails offer QR, hotspot instructions or an encrypted transfer file. Never invent an event from a typed ID.
3. Use authenticated encrypted transport with a vetted library, pinned owner identity and a device-bound membership grant. Rate-limit attempts, expire unused invitations, disallow replay and verify the grant on every import. Cache only role-allowed records. Persist the event under Joined after approval. Wi-Fi Direct is a possible fallback after device testing [11].
4. When apart, share an encrypted invite or change package through a channel the user selects and exchange its unlock secret separately. Require an owner-signed response to activate. This is asynchronous exchange. Show **Waiting for owner** until it arrives. Automatic remote discovery by ID would require additional infrastructure.
5. Counter writes locally even when disconnected. Give each station a unique prefix and increasing sequence, e.g. A-0001 and B-0001. Keep an immutable global entry UUID. Never issue the same station prefix to two active devices. A single gap-free sequence across disconnected phones is unavailable. Use one counter if that format is required.
6. Commit the entry, next sequence, outbound operation and optional print job atomically. Transfer signed operations with event ID, membership version, operation UUID, station sequence, record ID, base version and payload hash. Owner validates, applies each operation once and acknowledges only after commit. Retry unacknowledged operations. Do not resolve conflicting money edits by latest time.
7. Show **Saved here**, **Waiting to send**, **Received by owner** or **Needs review**. Show owner totals as provisional while stations are missing. Revoked offline devices may retain prior data. Reject new access, quarantine late changes for owner review and clear cached scope on reconnection. Do not claim immediate remote deletion.
8. Before closing, collect each station’s last sequence, check gaps, resolve corrections and reconcile cash. If a phone is missing, allow a clearly labelled provisional report. Never label an incomplete archive final.
## 5. A fast, reliable gift desk

**Example.** A guest says “திருச்சி ரவி ஆயிரத்து ஒன்று”. Suggest Town = திருச்சி, Name = ரவி, Amount = ₹1,001. Highlight uncertain text. The operator can change one field, tap Save & print and immediately serve the next person. If parsing fails, keep the transcript for correction. Never automatically post a spoken amount.

- Require an amount for money and a name or explicit Anonymous selection. Keep phone optional. Offer town, initials, relationship, household, side, occasion, notes and intermediary for gifts brought on another person’s behalf. Keep original script. Suggest prior matches without forcing merges.
- Quick amounts ₹101, ₹201, ₹501, ₹1,001, ₹2,001 and custom. Recent towns and session remain selectable. Clear personal data, payment mode overrides and amount after save. Show the selected default mode prominently. Provide Save only and Save & print. A repeat tap with the same submission ID cannot create a second entry.
- Support mixed gifts under one receipt with separate lines for cash, UPI, bank, cheque, gold, silver and articles. Record weight and unit, item description, quantity and optional photo. Keep estimated value outside money totals. Distinguish pending, confirmed and returned payments. A UPI reference or screenshot is supporting evidence only.
- Warn on similar name + town + amount within a short interval or matching reference. Show Review and Save separately. Do not suppress two genuine gifts. After posting, correction creates a linked reversal and replacement with operator, reason and timestamps. No silent deletion. Reprint the replacement under its own reference.
- Optional private **Given & received** view links consented family records across events. Search by town, household, phone suffix or name. Keep amounts out of suggestions on shared counters. Allow a reminder for an upcoming reciprocal event without prescribing a return amount.

### People, contacts and calls

Create people locally first. Show a call icon wherever a permitted phone is visible, including expense, vendor, client and gift details. Tap opens Android ACTION_DIAL with the number filled in. The user confirms the call [10]. If no dialer is available, offer Copy. Hide actions for missing or restricted numbers.

Offer **Pick contact**, **Save to phone** and **Refresh linked contact** using the system picker and insert/edit flows. Store a contact lookup reference where available plus an event snapshot. Review differences before changing either side. Optional two-way refresh for selected links needs explicit permission, a preview of changes and conflict handling. Never upload the address book or erase event history when a phone contact disappears. Do not merge relatives who share a number. Warn that the chosen system contacts account may sync independently. Permission denial leaves manual entry working.

### English plus one regional pack

- Settings → Language → Add language. Show UI translation, on-device speech and print sample as three separate readiness checks. Bundle reviewed English and Tamil resources for the pilot so switching works offline. For later packs, import a signed versioned data-only package with strings, vocabulary, number rules and compatible fonts. Validate before replacing the active pack. Switching preserves every historic name and receipt.
- Roadmap includes Hindi, Telugu, Kannada, Malayalam, Marathi, Bengali, Gujarati, Punjabi, Odia, Assamese and Urdu, subject to review. Test right-to-left layout, numeral variations and font shaping. Use English fallback for missing keys and never silently translate proper names.
- Add microphone actions to editable business fields, search, notes, event name, wishes, client payments and expenses. Exclude secrets. For choices such as payment mode, map speech to visible options and ask for confirmation. Keep keyboard entry universally available.
- Check Android on-device recognition availability before use. On supported Android versions use createOnDeviceSpeechRecognizer (API 31+), checkRecognitionSupport and triggerModelDownload (API 33+), with progress callbacks where supported [8]. Show Download, Waiting for network, Ready or Unavailable. The device speech service controls pack availability and may require user action. Provide system settings guidance otherwise. Never silently route audio online.
- Request microphone access only on tap. Show listening state, cancel and retry. Stop on leaving the screen. Avoid retaining raw audio. For amounts display digits and words, distinguish ₹101 from ₹1,001 and require a tap to commit. Test Tamil-English code switching, venue noise, no network and a missing recognizer.

## 6. Event accounts and closing the books

Keep three questions separate. How much did guests give? How much did the family spend? How much does the planner still owe or expect? Each posted movement has one source ID and a ledger purpose. Summaries link back to the same movement.

| Measure | Rule |
|---|---|
| Confirmed monetary gifts | Sum confirmed money lines net of reversals. Exclude pending transfers and goods. |
| Counter cash expected | Opening float + confirmed cash received − cash refunds − acknowledged handovers − authorised cash payouts. |
| Counter variance | Physically counted cash minus expected cash. Negative is short. |
| Family cash flow | Confirmed monetary gifts + other external receipts − family payments. Show funding separately. Exclude transfers between family counters. |
| Budget remaining | Budget − approved commitments, including the already paid portion exactly once. |
| Planner client due | Agreed fee + approved extras − discounts − net client payments. A negative amount is credit. |
| Vendor outstanding | Approved vendor bills − credit notes − net payments allocated to those bills. Track unallocated advances separately. |
| Planner project cash flow | Net client receipts − vendor payments − other project payments. Outstanding bills can still be due. |

Use signed 64-bit integer paise for money, integer milligrams for normalized metal weight and the original unit for display. Use Indian digit grouping, explicit currency and event-local dates. Reject invalid amounts and overflows. Store source device time and owner receipt time separately.

**Family example.** Counter A records ₹1,001 cash, ₹501 confirmed UPI, a pending ₹2,001 transfer and 2 g gold. Confirmed monetary gifts are ₹1,502. After handing ₹800 to the owner, expected drawer cash is ₹201. Counting ₹200 shows ₹1 short. The ₹800 transfer does not change gifts. Paying the planner ₹10,000 from the family bank makes the family’s net flow from confirmed gifts and that payment −₹8,498.

**Planner example.** On a ₹60,000 contract with ₹5,000 approved extras, the same ₹10,000 advance leaves ₹55,000 due. A ₹12,000 catering bill with ₹7,000 paid leaves ₹5,000 payable. Planner cash flow so far is ₹3,000. The family sees the ₹10,000 paid once. The planner’s ₹7,000 is an internal cost unless separately approved as a family reimbursement. Link the two views of the advance by one settlement reference and confirm both sides before marking matched.

**Close workflow**

1. Freeze new counter intake, collect pending changes and check duplicate or unconfirmed payments.
2. Count ₹500, ₹200, ₹100, ₹50, ₹20, ₹10 and coins or custom denominations. Capture payer and receiver confirmation for each handover. Record discrepancy reasons and preserve the original count.
3. Match advances, vendor invoices, payments and refunds. Show due dates and tap-to-call beside unpaid items. Include an optional planner task list with assignee and due time.
4. Produce owner-only PDF and UTF-8 CSV registers, a private family handover, station statements and planner settlement. Filter by date, session, side, town, mode and operator. Escape spreadsheet formulas in text fields. Redact phone numbers by default. Preview exactly what is included.
5. Verify backup, close read-only and keep search and reprints available. Owner reopening requires a reason and increments the report version without another event fee.

## 7. Two-inch thermal print studio

Design for the actual bundled 58 mm Bluetooth printer. Paper width and printable dots differ. Start with a selectable 384-dot trial profile and verify the margin ruler on hardware before shipping. Record printer model, transport, printable width, density if supported, feed, alignment and safe packet size. Confirm the actual command set and Bluetooth transport with the supplier. Never assume a cutter, BLE compatibility or physical print acknowledgement.

| Template | What the guest sees | Default privacy |
|---|---|---|
| Serial only | Large A-0042 and optional event initials | No name or amount |
| Keepsake | Couple photo, names, date, personalised wish and small serial | Amount hidden |
| Acknowledgement | Event, serial, guest name, type and optionally confirmed amount | Explicit opt-in for money |

**Sample keepsake**  
[Couple portrait]  
Kavya & Arjun · 18 Dec 2026  
உங்கள் அன்புக்கும் வாழ்த்துகளுக்கும் நன்றி!  
With love from our family · A-0042

**Editor flow.** Choose template → pick photo or camera → crop, straighten, rotate, zoom, reposition and mask → adjust brightness, contrast, gamma, sharpness and black threshold → compare original and exact monochrome dots → arrange text and image blocks → test → save for this event. Offer a reusable design without the prior couple’s image. Add movable text, borders, dividers, logo, local artwork, bilingual wishes, date, receipt fields, optional QR, alignment, margins, feed and copies. Generate a greeting from these layers locally. No cloud image model is required.

- Compare threshold, ordered dithering, Floyd–Steinberg and Atkinson against the same crop. Include a light portrait preset and a high-contrast text preset. Render shaped text at final dot width separately from photo dithering. Avoid re-scaling the final bitmap in the transport layer. Cache the processed header by source hash, crop, effects and printer profile.
- For the reported issue of **dark patches in light tones**, provide a short calibration strip with 10%, 25%, 50% and 75% patterns, fine lines and a small face crop. Compare the same raster across battery levels, paper rolls and print speeds where supported. Keep a moderate default. Do not assume a software filter fixes hardware banding.
- Pair and test before opening a counter. Request Bluetooth permissions only when needed [13]. Keep one active writer per printer. Keep the queue independent of the ledger. Save the template version and rendered payload or reproducible snapshot with each job. Removing or changing a template must not change a historic reprint.
- Track Queued, Sending, Sent, Failed and Outcome unknown. A disconnected printer never blocks saving the next guest. Retry safely before any bytes were sent. After an uncertain send, ask the operator to inspect paper before retrying. Reprints keep the original number, show COPY and create no financial record. Allow skipping a job and resuming later. Offer a private on-screen serial even without a printer.
- Pilot tests must include the bundled printer, Tamil ligatures, long names, a high-detail face, low battery, paper-out, mid-job disconnect and 100 consecutive receipts. Measure save latency, paper use and print backlog separately. Do not advertise universal compatibility before testing.

## 8. Media, device storage and recovery

**Local source of truth.** Store app-owned originals in private storage. Keep non-destructive edits, consent, owner, MIME type, byte count and content hash. For event sharing, transfer selected files directly over the approved local link. Verify length and hash, persist on the recipient device, acknowledge receipt and clean temporary staging. Resume failed transfers. A thumbnail alone does not count as delivery.

**Guest sharing.** Preview a stripped copy with location metadata and financial information removed. Use Android Sharesheet for a chosen external app or show a local QR for a nearby transfer. FunCol operates no public image URLs, hosted galleries or permanent relay. External apps control their own retention. Revoking access cannot recall an already delivered copy. Do not claim that WhatsApp guarantees deletion. Include received event media in the receiving device’s authorised backup scope. Send originals to the owner before marking that event backup complete.

**Drive is optional.** Settings → Backup → Connect Drive shows the chosen account and asks for minimal app-file access (drive.file) [9]. Use a user-visible FunCol folder for encrypted archives. A local file export and import via Android’s document picker must work independently. Sign-in cancellation, missing Google services, a full Drive or expired access never invalidates login or a saved entry.

1. Owner selects event or all owned events. Include schema version, event data, people snapshots, ledgers, audit trail, station acknowledgements, attachments, templates, wishes, language preferences and printer settings. Do not include passwords, active sessions, OAuth tokens, private device keys or unused invitations.
2. Take a transactionally consistent database snapshot with a media manifest. Use authenticated encryption from a maintained library, a random archive key and a portable recovery secret protected by a reviewed password-based key derivation method. Keep local keys protected by Android Keystore. Confirm the recovery secret before first backup. Warn that losing the secret can prevent recovery. Never rely on the old phone’s Keystore alone for restore.
3. Offer Backup now, scheduled daily backup when connected, Wi-Fi only and backup after closure. Queue while offline. Upload a new version, verify integrity then mark success. Keep the last three verified archives by default and allow pinning the final event. Never prune the last good copy after a failed upload. Show separate timestamps for local save, owner receipt and verified Drive backup.
4. Show missing media and unreceived counters explicitly. Allow an incomplete snapshot labelled Partial. Provide encrypted emergency export of each helper’s pending changes for owner import. A helper cannot back up the complete owner ledger.
5. Restore on a clean phone by selecting the archive, entering the recovery secret and authenticating the manifest. Check schema compatibility, free space, record counts, totals and attachment hashes in staging. Preview differences, preserve the current data, then atomically restore with rollback. Never add restored amounts to the existing ledger. Rotate ownership epoch on replacement, re-pair helpers and quarantine outstanding old-device operations for review. Keep a local safety copy until verification.
6. Exclude sensitive databases, media, tokens and keys from unintended Android cloud and device-transfer backups using tested platform rules [12]. Offer independent controls for removing a local event and deleting selected Drive archives. Explain what remains on other devices.

## 9. Engineering handoff

Select Android in AI Studio. Use Kotlin, Compose, ViewModel, StateFlow, Room over SQLite, app-private files and WorkManager for deferrable backup. Organise one app into feature packages with small interfaces for device capabilities. Keep the ledger usable when every adapter is unavailable. Export a Gradle project for physical-device testing. Do not replace unavailable native APIs with browser storage or pretend the preview verified hardware.

| Package | Responsibilities and key records |
|---|---|
| identity, access | DemoSession, LocalIdentity, Device, EventMembership, RoleGrant, Invitation |
| events, activation | Draft, Entitlement, Event, Session, Counter, CloseSnapshot |
| people, ledger | Person, Household, EventPerson, Gift, GiftLine, Correction, Payment, Handover, CashCount |
| planning | Contract, ChangeOrder, VendorBill, Allocation, Budget, Task |
| print, media | MediaAsset, TemplateVersion, PrinterProfile, PrintJob, DeliveryReceipt |
| transfer, recovery | Operation, Ack, Conflict, AuditEntry, BackupManifest, RestoreRun |
| platform | SpeechInput, LanguagePack, ContactLink, DriveStore, LocalTransport, PrinterTransport, PurchaseProvider |

**Data integrity rules**

- Scope every event row and query by event UUID. Use foreign keys and unique constraints on event + station + sequence, operation UUID, draft consumption and submission ID. Separate receipt numbers from internal keys. Index event/date, event/person and normalized town/name. Keep raw spelling alongside searchable forms.
- Model entries as transactions and lines. Store counterparty, category, mode, status, ledger purpose, operator, source reference and occurrence time. Derive totals from posted lines. Keep expected obligations separate from settled movements. Avoid mutable running totals as the only record.
- Use database migrations with fixture tests. Disable destructive migration. Handle storage full before claiming success. No names, phone numbers, amounts, pictures or secrets in logs or telemetry. Validate attachment size, file type and archive paths. Redact sensitive screens in Recents.
- Each phase returns changed files, build instructions, test evidence, unsupported hardware and remaining risks. Before release, check dependency reports and merged manifest, test without Google services and verify no unexpected traffic. Never report a simulated transfer, payment or print as a real result.

## 10. Build order and acceptance criteria

| Phase | Working deliverable | Exit condition |
|---|---|---|
| 1 · Offline foundation | Demo registration, login, home, mock payment, creation, both dashboards, local ledger, basic contacts, sample slips, Join screen | Airplane-mode walkthrough and persistence tests pass. Join shows setup required until a real peer exists. |
| 2 · Live counter | English/Tamil, on-device dictation, contacts, template editor, actual printer queue and cash handover | One full rehearsal on the target phone and printer, including faults |
| 3 · Team and settlement | Durable local identity, roles, encrypted nearby pairing, offline merge, media transfer, planner balances and reports | Two phones reconnect without duplicating money or exposing private records |
| 4 · Recovery and pilot | Protected storage, archive restore, Drive opt-in, final reports, localisation review and release hardening | Clean-device recovery and supervised event rehearsal pass |
| 5 · Commercial activation | Approved pricing, purchase verification, restore policy, hardware support and distribution review | No demo credentials or mock payment unlock in a commercial build |

### Test scenarios for the developer

| ID | Action | Expected result |
|---|---|---|
| T01 | Clean install offline, use wrong credentials, then admin/admin | Error then demo home. No network or permission wall. |
| T02 | Register manager, rotate, open dialer, return, remove task, reopen | Same task survives interruptions. Fresh Login after removal. Temporary ID no longer authenticates. Posted demo entries survive. |
| T03 | Explore, join, cancel Payment, press OK twice, save twice | No paywall on exploration or join. One draft, event, owner membership and entitlement consumption. |
| T04 | Create family and planner events, reopen each | Correct fee label, correct dashboard and no recurring charge. |
| T05 | Enter wrong ID, replay QR, then approve a fresh join | First two rejected. Correct event appears in Joined only after approval. |
| T06 | Helper attempts owner export, unrelated event lookup and direct navigation to totals | UI and repository reject. Restricted records absent on helper device. |
| T07 | Two disconnected counters record 50 gifts each. Reconnect and resend all operations twice | Exactly 100 gifts and distinct references. Partial totals labelled until complete. |
| T08 | Revoke an offline helper, import its late changes | Owner review required. No silent posting or loss. |
| T09 | Run both worked examples in section 6 | ₹1,502 confirmed, ₹1 short, ₹55,000 client due and ₹5,000 vendor due. |
| T10 | Dictate Tamil amount, deny microphone, remove speech model | Review before posting. Manual entry remains possible. No online audio fallback. |
| T11 | Deny contacts and Bluetooth, save a gift, reconnect printer | Local save succeeds. Queue recovery creates no duplicate gift. |
| T12 | Interrupt after sending part of a receipt, edit template, reprint | Unknown outcome warning. Original layout and serial retained with COPY. |
| T13 | Share a portrait, break link, resume and verify | Matching hashes on both phones. No FunCol-hosted gallery. Authorised media in archive. |
| T14 | Fill Drive, corrupt a backup, use wrong secret, restore good archive to new phone | Last good version preserved. Invalid restores leave live data intact. Counts, money and media match on valid restore. |
| T15 | Enter same guest twice, correct one, close and reopen | Warning permits genuine second gift. Traceable correction and versioned reports. |
| T16 | Interrupt local save with storage failure, kill app after a successful save | No false success or half-entry. Durable transaction and print queue recover together. |
| T17 | Render Tamil and English on real 58 mm paper with long names and multiple photos | No clipped glyphs, hidden amounts remain private and calibration pattern is readable. |

**Proposed pilot targets, not measured results.** On the intended low-cost Android phone, test 10,000 entries per event, 95th-percentile local save under 300 ms excluding printing, ten common typed entries with median time under eight seconds after practice, and zero lost or duplicated committed entries in the fault tests. Observe first-time family users and paid counter staff separately. Ask each to add a gift, correct an error, find a person, print again and explain the cash difference without coaching.

## 11. AI Studio starter prompt

Paste the following with this specification attached. If attachment import is unavailable, paste the specification as text.

> Build FunCol for DnA Techy Solutions in Android mode using Kotlin and Jetpack Compose. Treat this proposal as the product and test contract. Implement Phase 1 now as a runnable native Gradle project. Keep later capabilities behind small interfaces with honest unavailable states. Do not create a web app, Firebase project, hosted backend or runtime AI service. First show the package layout and local schema, then implement the working flow in the same task. Include admin/admin only in demo, temporary family and manager registration, login after task removal, persistent demo records, free exploration and Join by ID, demo Payment with bottom OK before the event form, one entitlement per event, profile-specific dashboards, fast gift entry, expenses, client/vendor accounting, people, receipt preview and the section 6 examples as separate test fixtures. Enforce event permissions in the data layer. Do not manufacture a successful remote join. Run relevant unit and UI tests where supported, report exactly what ran, list physical-device checks still needed and provide the exported source. Preserve the database and working flows in later phases.

For follow-up builds, ask for the next phase by number, include the latest source and require regression tests from earlier phases. Do not ship Phase 1 with real money or customer data.

## 12. Evidence and implementation references

Product descriptions are useful for feature discovery. Confirm current pricing, device support and policies before launch.

1. [Moi Gift — Google Play](https://play.google.com/store/apps/details?id=com.moigift.app)
2. [MoiMoney — Google Play](https://play.google.com/store/apps/details?id=com.doubleclouds.moimoney)
3. [LetzBill Moi — features and plan](https://moisoftware.com/?lang=en)
4. [OorBiz eMoi — counter and printer workflow](https://www.oorbiz.com/emoi-moi-panam-app)
5. [Eventzloop — Google Play](https://play.google.com/store/apps/details?id=com.eventzloop.app)
6. [Thermer — Google Play](https://play.google.com/store/apps/details?id=mate.bluetoothprint)
7. [Google AI Studio — native Android build mode](https://ai.google.dev/gemini-api/docs/aistudio-build-mode)
8. [Android SpeechRecognizer — support checks and downloads](https://developer.android.com/reference/android/speech/SpeechRecognizer)
9. [Google Drive API — choose access scopes](https://developers.google.com/workspace/drive/api/guides/api-specific-auth)
10. [Android common intents — dial and contacts](https://developer.android.com/guide/components/intents-common)
11. [Android — Wi-Fi Direct discovery](https://developer.android.com/develop/connectivity/wifi/nsd-wifi-direct)
12. [Android — backup and transfer rules](https://developer.android.com/identity/data/autobackup)
13. [Android — Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)
14. [Google Play Billing — purchase verification](https://developer.android.com/google/play/billing/security)
