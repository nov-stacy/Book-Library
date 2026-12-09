# ISSN scanning implementation plan

> **For agentic workers:** Use superpowers:executing-plans for inline execution.

**Goal:** Recognize ISSN barcodes and fill new/existing cards.
**Architecture:** Extend Issn with checked GTIN conversion; route scanner results as independent ISBN or ISSN extras. Reuse existing card/save flow and stable IDs.
**Tech Stack:** Java 17, Android 23+, CameraX, ML Kit, JUnit.
**Spec:** ../specs/2026-12-01-issn-scanning-design.md

## Global Constraints

- Preserve existing dirty checkout and ISBN lookup behavior.
- No unique ISSN or ID derived from ISSN; preserve selected BookKind.
- No extra dependencies, no personal-device writes.

## Review Focus

- GTIN checksum differs from ISSN checksum; X must be reconstructed.
- Variant digits are not issue numbers.
- ISSN-only and ISBN-only modes must reject the opposite identifier.
- Continuous scans with a shared ISSN must allow distinct cards and receipts.
- Cancel/rotate during property scanning must preserve draft input.

### Task 1: Conversion and scanner

- [x] Add failing conversion tests for valid examples, variants, X, invalid checksums and unrelated EANs.
- [x] Implement `Issn.fromEan13(String)`; unit tests must pass.
- [x] Add scanner instrumentation tests; route valid scanned codes through `deliverBarcode(String)` to the proper Intent extra and mode filter.

### Task 2: Card flows and validation

- [x] Add failing tests for new ISSN card, repeated issues, existing ISBN preservation, property scan cancel/rotation and ISBN-only mode.
- [x] Implement result routing and ISSN property scan action, update labels and docs.
- [x] Verify actual ML Kit decoding of a generated EAN-13 fixture.
- [x] Run unit tests, related Android suites, assembleDebug and lintDebug.
- [x] Request independent review; fix substantive findings; deliver updated APK.

## Execution record

- Baseline unit suite passes before scanner changes.
- Work inline on current checkout, retaining prior ISSN and unrelated user changes.

- Conversion tests RED (missing fromEan13) → GREEN. Real ML Kit fixture decode passed.
- Camera/card tests initially RED for missing routing/actions. Generic scan, shared ISSN and ISBN-only mode then passed.
- Rotation test uses real scanner orientation change because ActivityScenario.recreate requires its stopped host to resume. Test exposed raw input erased by asynchronous dialog dismissal. Removed the dismissal listener during camera handoff, preserving pending input.

- Final build: testQaUnitTest 162 total / 0 failures / 6 skips (156 passed); assembleDebug, assembleQaAndroidTest and lintDebug successful. Rotation cancellation regression GREEN in all four IssnScanTest cases.

- Direct broad instrumentation: 38 tests, OK; includes scanner camera lifecycle, receipt navigation, add/cancel/return, field editor and save lifecycle suites.
- Independent review: no actionable issues. Physical-camera/printed-page recognition not exercised; real ML Kit decoding used a static EAN-13 fixture on the emulator. Additional issue barcode decoding remains explicitly outside scope.
- Screenshot inspected: reports/issn-scan-2026-12-01/issn-scan-demo/scanned-issn.png.
