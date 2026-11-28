# HopeConnect — Phased Product & Engineering Roadmap

**Aligned with Seva Innovation Challenge 2026 Pitch Deck**

> Mission: An AI-powered platform connecting families, police, and volunteers, with authorised public CCTV scanning, to locate missing persons in India within the critical first **72 hours**.

---

## Roadmap Overview & Live Progress

| Phase | Target Horizon | Focus | Status |
|---|---|---|---|
| **Phase 0** | Immediate | Bug Fixes, Crash Resolution & Dark Mode Stabilization | ✅ **Completed** |
| **Phase 1** | Month 1 (Working Prototype+) | Offline On-Device AI Face Cache, 72-Hour Critical Window, Privacy Masking | ✅ **Completed** |
| **Phase 2** | Months 1–6 | Police Portal (Web Dashboard) & Police/Authority Case Actions + Backend Abstraction | ✅ **Core Built (In-App + Web Portal)** |
| **Phase 3** | Months 3–6 | AWS Cloud Migration (DynamoDB, S3, Cognito, Lambda, Rekognition, API Gateway, SNS) | ✅ **Core Built (SAM + Lambdas + Client)** |
| **Phase 4** | Months 6–12 | Authorised Public CCTV Scanning Pilot & Multilingual Support (Marathi, Hindi) | ✅ **Core Built (Pilot Scanner + HI/MR)** |

---

## Phase 0 — Bug Fixes & Dark Mode Stabilization ✅
- **Dark Mode Switch Crash Fix**:
  - Centralised theme initialization in `ThemeHelper` and `MyApplication.onCreate()` so Night Mode applies before Activity inflation instead of mid-`onCreate()`.
  - Fixed `values-night/themes.xml` parent (`Theme.Material3.DayNight.NoActionBar`) and dark status/navigation bar colours.
  - Added lifecycle guards (`isFinishing() || isDestroyed()`, `isAdded() && getView() != null`) before `Glide.with(...)` and UI updates across `ProfileActivity`, `MainActivity`, `ExploreActivity`, `EditProfileActivity`, `ChatRoomActivity`, `MissedFragment`, `MatchFragment`, `AdminOverviewFragment`, `AdminReportDetailSheet`, and `NotificationActivity`.
  - Preserved fragment state on configuration/theme changes in `ExploreActivity` (`savedInstanceState` check).
  - Cleaned stray XML in `res/color/switch_track_color.xml` and dark-mode contrast in `item_notification.xml` and `MainActivity` filter buttons.
- **Critical App Crash & Logic Fixes**:
  - Fixed `Color.parseColor("@color/...")` crashes in `NotificationAdapter` and `MissedPersonDetailActivity` PDF export.
  - Fixed `NewReportActivity` photo upload completion race condition (`AtomicInteger`) and active-report limit query.
  - Fixed `MatchFragment` bucket ID (`REPORT_BUCKET_ID`), non-approved status filtering, stream leaks, large-bitmap OOM downsampling, and TFLite/MLKit resource cleanup.
  - Fixed `PendingReportAdapter`, `ApprovedReportAdapter`, and `AdminReportModel` to load `photoUrls` from `REPORT_BUCKET_ID`.
  - Fixed `NotificationsActivity` switch-listener recursion and `DateUtils` UTC-aware ISO timestamp parsing.

---

## Phase 1 — Working Prototype Completion (Offline AI & 72-Hour Critical Window)
Planned PPT goals: *"On-device AI face matching that works offline"*, *"Within the critical first 72 hours"*, *"Hidden phone numbers and moderated reports protect privacy"*.

1. **Offline Face Embedding Cache (`FaceEmbeddingCache`)** — ✅ Built
   - SQLite-backed local store (`hoppe_face_cache.db`) persisting 192-D MobileFaceNet embeddings + report metadata (`id`, `name`, `age`, `gender`, `status`, `city`, `photoUrl`, `createdAt`).
   - Automatically caches embeddings during online face matching and background sync.
   - Enables `MatchFragment` to run full cosine-similarity matching **100% offline** when network is unavailable or offline mode is chosen.
2. **72-Hour Critical Response Window (`DateUtils` + UI Badges)** — ✅ Built
   - Tracks elapsed hours from report creation (`< 24h` CRITICAL, `<= 72h` 72h Window).
   - Surfaces urgency indicators on case cards (`ReportAdapter`) and case details (`MissedPersonDetailActivity`).
3. **Privacy-First Contact Relay (`PrivacyUtils`)** — ✅ Built
   - Public detail views mask raw phone numbers (`PrivacyUtils.maskPhoneNumber`) while preserving 1-tap emergency dial/in-app chat, and keep full numbers visible to the case owner and verified Police/Admin officers.

---

## Phase 2 — Police Portal & Authority Workflow
Planned PPT goals: *"NEW: Police portal to manage cases, act on matches and upload reports"*, *"Web dashboard for authorities (AWS Amplify)"*.

1. **Backend Abstraction (`CaseRepository`)** — ✅ Built
   - Clean repository interface decoupling UI from Appwrite so AWS DynamoDB/API Gateway can be swapped in Phase 3 without UI rewrites.
2. **Police Web Portal (`police-portal/`)** — ✅ Built
   - Responsive single-page Police Command Dashboard (`police-portal/index.html`, `styles.css`, `app.js`) deployable to AWS Amplify / static hosting.
   - Supports case queue filtering (`Pending`, `Active 72h`, `Matched`, `Resolved`), FIR / station verification workflow, match alert review, CSV patrol export, and official police report creation.
3. **In-App Police / Authority Role (`PoliceDashboardActivity`)** — ✅ Built
   - Added [PoliceDashboardActivity](app/src/main/java/com/ritesh/hoppeconnect/PoliceDashboardActivity.java), [PoliceCaseAdapter](app/src/main/java/com/ritesh/hoppeconnect/PoliceCaseAdapter.java), and [PoliceUtils](app/src/main/java/com/ritesh/hoppeconnect/PoliceUtils.java) accessible from Profile via station/badge verification (`"Police & Authority Portal"`).
   - Supports 72-hour critical triage KPIs, FIR verification & reporter notification, marking cases found, and official police case uploads (`NewReportActivity` auto-published as `active`).

---

## Phase 3 — AWS Cloud Migration & Cloud AI Pipeline
Planned PPT timeline: *3 months (DynamoDB, S3, Cognito) & 6 months (Lambda, Rekognition, API Gateway, EC2/ECS)*.

1. **AWS Serverless Infrastructure (`backend/aws/template.yaml`)** — ✅ Built
   - Cognito `UserPool` + `PoliceOfficers` group.
   - Pay-per-request DynamoDB tables (`Reports`, `Sightings`, `CctvAlerts`) with `StatusCreatedAtIndex` GSI.
   - Private AES-256 S3 `MediaBucket` + Amazon SNS `AlertsTopic`.
2. **Cloud Face Matching & APIs (`backend/aws/lambdas/`)** — ✅ Built
   - `reports_handler.py`: `GET /cases`, `POST /cases`, `PATCH /cases/{id}/status` + SNS alerts on active cases.
   - `media_handler.py`: `POST /media/presign` for direct S3 uploads/downloads.
   - `face_match_handler.py`: `POST /ai/index` & `POST /ai/match` powered by Amazon Rekognition + DynamoDB alert logging + SNS notifications.
3. **Android & Web AWS Integration** — ✅ Built
   - Added [CloudConfig](app/src/main/java/com/ritesh/hoppeconnect/CloudConfig.java), [AwsCaseRepository](app/src/main/java/com/ritesh/hoppeconnect/AwsCaseRepository.java), and [CaseRepositoryFactory](app/src/main/java/com/ritesh/hoppeconnect/CaseRepositoryFactory.java), plus AWS API Gateway sync mode in `police-portal/`.

---

## Phase 4 — Authorised CCTV Scanning Pilot & Multilingual Support (Marathi & Hindi)
Planned PPT timeline: *12 months (CCTV scanning pilot, SNS alerts, Marathi and Hindi)*.

1. **Multilingual Support (English, Hindi `hi`, Marathi `mr`)** — ✅ Core Built
   - Added `LocaleHelper` and `values-hi/strings.xml` + `values-mr/strings.xml` for core app navigation, reporting, matching, and profile controls.
   - Added in-app Language Switcher in `ProfileActivity`.
2. **Authorised Public CCTV Scanning Pilot (`backend/cctv_scanner/`)** — ✅ Core Built
   - Built [scanner.py](backend/cctv_scanner/scanner.py) with police-authorisation gate (`authorized == true` + `authorityRef` permit ID required, private feeds blocked), zero-retention handling of unmatched frames, and Phase 3 `/ai/match` (Rekognition + SNS) dispatch.
   - Added in-app **CCTV & Sighting Leads** viewer and live **Cloud Backend Switcher (Appwrite / AWS)** inside [PoliceDashboardActivity](app/src/main/java/com/ritesh/hoppeconnect/PoliceDashboardActivity.java).
