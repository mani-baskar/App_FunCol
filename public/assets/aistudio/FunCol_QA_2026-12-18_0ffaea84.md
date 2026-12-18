# FunCol emulator QA · 18 Dec 2026

23 Pass · 15 Partial · 4 Fail · 1 Blocked across 43 manual cases. Separately, all 10 Gradle tests passed, including 8 FunCol domain and repository tests.

Phone 5554 API 37 as Owner and Pixel Tablet 5556 API 35 as Counter. Local SDK debug signing and a temporary Java trust store of Windows roots were used. No app source changes. TC-22 through TC-26 used ADB port forwarding for live traffic after direct pairing failed. This does not establish home Wi-Fi compatibility. Forwarding removed and original network states restored. Test data remains on the emulators. Generate a new invite for future tests.

| Case | Result | Observation |
|---|---|---|
| TC-01 | Pass | Both fresh installs opened Login in airplane mode without permission prompts. |
| TC-02 | Pass | wrong / 1234 showed inline rejection. |
| TC-03 | Pass | Visibility toggled. Demo banner and both profiles visible. |
| TC-04 | Pass | Blank, reserved admin and mismatched credentials rejected. mani1 entered as Mani · Event manager. |
| TC-05 | Partial | Rotation retained Client view. Home and Recents exercised. Removal returned to Login, mani1 rejected, QA Planner persisted. Dialer return blocked. |
| TC-06 | Pass | Home cards hid amounts. Joined showed Counter B, transfer time and ID. Join visible. |
| TC-07 | Pass | Activation showed one event and no payment. Back left My events empty. |
| TC-08 | Pass | Repeated activation created Trichy Muhurtham FC-8BWZ-DB3U, Station A. Draft uniqueness also tested in Room. |
| TC-09 | Partial | Copy tapped, family and planner dashboards verified. Planner FC-HNNF-ZG5M reopened without activation. Clipboard contents not read. |
| TC-10 | Pass | Senthil Trichy ₹1,001 A-0001. Name and amount cleared, recent town shown. |
| TC-11 | Pass | Retest A-0003 included ₹501, 2 g and Silver Lamp. ₹4,806 → ₹5,307. Earlier A-0002 contained only goods after an unverified tap. |
| TC-12 | Fail | Pending UPI ₹2,001 excluded from ₹5,508 but confirmed count rose 9 → 10. OverviewAndLedgerScreens.kt line 115 labels activeGiftCount as confirmed. Returned status not exercised. |
| TC-13 | Pass | Repeat within window flagged A-0005. Save separately created A-0006. |
| TC-14 | Pass | A-0001 REVERSED with Wrong amount. A-0007 ₹2,001. Combined total ₹8,510 as expected. |
| TC-15 | Pass | Serial showed B-0001 alone. COPY queued in Print Studio. Owner total unchanged. |
| TC-16 | Partial | Speak triggered permission. Denied then granted once. Manual entry worked. Fallback text and audio recognition not verified. Parser unit test passed. |
| TC-17 | Pass | ₹1,502 confirmed, ₹2,001 pending, 2 g, ₹201 expected, ₹1 short, −₹8,498 net. |
| TC-18 | Pass | Overview, Client and Vendors matched ₹55,000 due, ₹5,000 payable and ₹3,000 flow. |
| TC-19 | Partial | Eye masked rupees. Android SECURE flag observed. Recents image and screenshot blocking not independently inspected. |
| TC-20 | Pass | FC-ZZZZ-9999 rejected without creating an event. |
| TC-21 | Fail | Tablet could ping phone, discovery empty. Manual 10.0.2.17:34661 left tablet waiting over 45 s without Owner prompt. Tunnel allowed approval. Root cause unresolved. Join screen retains waiting state on failure. Check JoinAndTeamScreens.kt around 334 and FunColViewModel.kt around 718. |
| TC-22 | Pass | Used invite rejected on replay through tunnel after revocation. |
| TC-23 | Fail | After approval Counter landed on Overview with expense and cash flow fields (zero). Only Counter and More tabs. No evidence of actual Owner amounts leaking. Counter tab opened correct form. |
| TC-24 | Pass | Wi-Fi off. Five local gifts B-0001 through B-0005. Waiting badges observed. ADB tunnel remained configured without a sync action. |
| TC-25 | Partial | Tunnel sync delivered five gifts ₹3,805. Second sync already acknowledged. No duplicate. Direct Wi-Fi unverified. |
| TC-26 | Partial | B-0006 recorded before revoke, sent afterwards via tunnel. Quarantined. Accept added ₹201 once. Post-revoke creation not tested. |
| TC-27 | Partial | Exported package transferred via ADB. Import after acceptance said Imported 1 but total stayed 9 gifts ₹5,508. Fresh package-only merge not verified. |
| TC-28 | Fail | Call on phone Gift and tablet Client and history left FunCol in foreground. Check PlatformIntents.kt resolveActivity and Android package visibility. No call placed. |
| TC-29 | Partial | Contact picker and Contacts editor launched. Existing private contacts not imported. Account selection prevented prefill verification. |
| TC-30 | Pass | Decor ₹15,000 booked, ₹5,000 paid. Picker used project icon. Due and unpaid ₹10,000, budget left ₹35,000. No storage prompt. |
| TC-31 | Partial | QAHistory GIVEN ₹1,001 saved. Autocomplete isolation not verified. |
| TC-32 | Partial | 384-dot preview present. Template controls exercised. Visual output unverified. |
| TC-33 | Partial | Dither controls exercised. Calibration reported no printer. No physical comparison. |
| TC-34 | Pass | Save and print saved B-0006 and queued slip with no printer message. |
| TC-35 | Blocked | No paired 58 mm printer. |
| TC-36 | Partial | Tamil and Moi selected. Tamil navigation appeared, readiness body remained English. Full term propagation not verified. Returned to English. |
| TC-37 | Pass | Translation, speech permission and Tamil print font readiness listed. |
| TC-38 | Pass | Freeze blocked entries. ₹4,605 less ₹500 handover, 8×500 + 100 + 5 matched ₹4,105. Overview retained Matched. Reopening count form misleadingly shows zero and Short ₹4,105 until re-entry. |
| TC-39 | Partial | PDF and CSV export controls exercised with masking off and on. Sharesheet opened. CSV EF BB BF, six bullets + 1122 vs full test number, apostrophe before =SUM(A1:A5). PDF body and Tamil CSV not verified. |
| TC-40 | Partial | Read-only hid entry, retained search and Copy. Reopened with Missed late uncle gift, v1 → v2 without fee. Audit row and closed search result not inspected. |
| TC-41 | Partial | Verified timestamp and 16,494-byte backup generated. Share sheet lacked local Save. ADB copied QA-prefixed file to Downloads. |
| TC-42 | Pass | Empty test copy and wrong password rejected. Raw BAD_DECRYPT message needs plain wording. Original empty copy removed. |
| TC-43 | Pass | Preview 9 gifts, 0 expenses. Applied restore retained ₹5,508 and 9 gifts. Backup predates later entries. |
