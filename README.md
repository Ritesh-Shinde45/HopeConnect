# HopeConnect

**An Android & AWS cloud platform that helps families, volunteers, and police reunite missing persons in India within the critical first 72 hours.**

> Over 1,00,000+ people go missing in India every year. HopeConnect exists so that no family has to wait in silence during the critical 72-hour search window.

HopeConnect combines **on-device AI face recognition (MobileFaceNet TFLite)**, **AWS Free-Tier serverless backend & Amazon Rekognition**, a **Police & Authority Portal (Web + In-App)**, an **Admin Command Console**, **Live CCTV Feed Demo Scanner**, **native Android system notifications**, and **complete English / Hindi / Marathi localization**.

---

## Download & Repository

- **APK Release**: [HopeConnect APK (v1.0.3)](https://github.com/Ritesh-Shinde45/HopeConnect-App/releases/download/v1.0.3/HopeConnect.apk)
- **Repository**: [HopeConnect on GitHub](https://github.com/Ritesh-Shinde45/HopeConnect-App.git)
- **Supported Android**: Android 7.0+ (API 24–35)

---

## Core Capabilities

### 1. Citizen & Community Mobile App (Android)
- **Missing Person Reporting**: Upload up to 5 photos, capture live GPS coordinates, add up to 3 emergency contacts, attach supporting PDF documents, and file reports directly to AWS S3 + DynamoDB.
- **72-Hour Critical Window Priority**: Urgent cases (`< 24h` / `< 72h`) display live countdown badges and rise to top triage queues.
- **Offline On-Device AI Face Matching (`MobileFaceNet.tflite`)**: Compares faces locally via TensorFlow Lite without sending private gallery images externally when offline, with optional **AWS Rekognition Cloud Face Match**.
- **Community Sighting Alerts & Verification**: Citizens tap *"I've Seen This Person!"* to share location/contact leads. Reporters can call/chat with watchers and confirm resolved helps to award community achievement badges.
- **Private In-App Chat**: Reporters, families, and witnesses communicate in real time without exposing personal phone numbers.
- **Notifications + Android System Tray Alerts**:
  - Clean categorized Notifications screen (`Announcements`, `All Reports`, `Mine`) with persistent read state and dark/light mode support.
  - Native **Android Notification Panel alerts** (`SystemNotificationHelper` + `NotificationSyncJobService`) notify users on Admin Announcements, sighting tips, police verification, and case status changes.
- **Multilingual UI (English, हिंदी, मराठी)**: Complete app-wide localization across navigation, Home, Explore, Face Match, New Report, Case Details, Notifications, Profile, Auth, Chats, Police Portal, and Admin Console (`LocaleHelper` + `values/`, `values-hi/`, `values-mr/`).
- **Email OTP Authentication (`$0` AWS Free Tier)**: Register/verify accounts or reset passwords using 6-digit email OTP backed by AWS Cognito + Lambda without paid SMS charges.

### 2. Police & Authority Portal (`police-portal/` + `PoliceDashboardActivity`)
- **Live AWS Sync**: Connects directly to Amazon API Gateway + DynamoDB + S3 + Rekognition (`Mode: Live AWS Sync`).
- **72-Hour Triage & FIR Verification**: Review pending reports, attach official station & FIR numbers, verify & publish cases, or file official police cases directly as `active`.
- **AI & CCTV Match Dispatch**: Review cloud/device face-match hits with similarity scores and dispatch alerts to stations and families.
- **Live CCTV Demo Scanner Tab**: Stream a **laptop webcam**, **smartphone IP camera**, or **recorded `.mp4` clip** directly in the portal and run live frame capture against active missing-person reports via Amazon Rekognition (`/face-match`).
- **CSV Export**: Export filtered triage reports directly from the web portal.

### 3. Admin Command Console (`AdminDashboardActivity` + Fragments)
- **Platform Analytics & Quick Actions**: Live user stats, blocked accounts, case status breakdown (`Pending`, `Approved`, `Found`, `Flagged Fake`, `Resolved`), recent activity feed, and 1-tap access to Police Portal, Sighting Leads, and AI/CCTV Alerts.
- **Moderation & Case Controls**: Approve/reject/flag reports, mark found, delete spam cases, index case photos into Amazon Rekognition, or chat directly with reporters.
- **User Role & Access Management**: Filter registered/suspended/admin/police users, suspend/reactivate accounts, and promote users to `Police` or `Admin`.
- **Broadcast Announcements & Data Export**: Send real-time announcements to users (delivered to Android system tray + in-app Announcements tab) and export Users/Reports CSV or JSON.

---

## Architecture (100% AWS Serverless Free-Tier)

HopeConnect migrated completely from Appwrite to a unified **AWS SAM** serverless stack (`backend/aws/template.yaml`):

| Layer | AWS Service / Technology |
|---|---|
| **Mobile App** | Android (Java + Kotlin), Material 3, ViewBinding, Glide, OkHttp, Gson, TFLite |
| **API Layer** | Amazon API Gateway HTTP API (`HttpApi`) |
| **Compute** | AWS Lambda (`AuthUsersFunction`, `ReportsFunction`, `MediaPresignFunction`, `FaceMatchFunction`, `CommunityFunction`) |
| **Database** | Amazon DynamoDB (`Users`, `Reports`, `Sightings`, `Notifications`, `Helps`, `Announcements`, `Chats`, `Messages`, `CctvAlerts`) |
| **Media Storage** | Amazon S3 (`MediaBucket` via presigned PUT/GET URLs via `AwsStorageHelper`) |
| **Authentication** | Amazon Cognito (`UserPool`, `UserPoolClient`, Email OTP verification & password recovery) |
| **Cloud AI & CCTV** | Amazon Rekognition (`SearchFacesByImage`, `IndexFaces`, `CompareFaces`) |
| **Web Portal** | Vanilla HTML/CSS/JS (`police-portal/`) with live browser webcam + file frame scanner |
| **CLI CCTV Worker** | Python OpenCV + Boto3/API worker (`backend/cctv_scanner/demo_live_feed.py`) |

---

## Project Structure

```text
hoppeconnect/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/
│       │   │   └── MobileFaceNet.tflite
│       │   ├── java/com/ritesh/hoppeconnect/
│       │   │   ├── AwsApiClient.java                # Central AWS HTTP API client
│       │   │   ├── AwsStorageHelper.java            # S3 presigned media upload/URLs
│       │   │   ├── LocaleHelper.java                # EN / HI / MR app-wide switching
│       │   │   ├── SystemNotificationHelper.java    # Android system tray channels & alerts
│       │   │   ├── NotificationSyncJobService.java  # 15-min background notification poller
│       │   │   ├── FaceMatcherHelper.java           # On-device TFLite MobileFaceNet matcher
│       │   │   ├── MainActivity.java / ExploreActivity.java / ProfileActivity.java
│       │   │   ├── NewReportActivity.java / MissedPersonDetailActivity.java
│       │   │   ├── NotificationActivity.java / ChatsActivity.java / ChatRoomActivity.java
│       │   │   ├── PoliceDashboardActivity.java / AdminDashboardActivity.java
│       │   │   └── ... (Fragments, Adapters, Models)
│       │   └── res/
│       │       ├── layout/                          # Material 3 light & night-mode layouts
│       │       ├── values/strings.xml               # English strings
│       │       ├── values-hi/strings.xml            # Hindi strings
│       │       └── values-mr/strings.xml            # Marathi strings
│       └── test/
├── backend/
│   ├── aws/
│   │   ├── template.yaml                            # AWS SAM infrastructure definition
│   │   ├── samconfig.toml
│   │   ├── lambdas/
│   │   │   ├── common.py
│   │   │   ├── auth_handler.py                      # Users, roles, Cognito Email OTP
│   │   │   ├── reports_handler.py                   # Cases, sightings, 72h sorting
│   │   │   ├── media_handler.py                     # Presigned S3 upload/download
│   │   │   ├── face_match_handler.py                # Amazon Rekognition face indexing/matching
│   │   │   └── community_handler.py                 # Notifications, Helps, Announcements, Chats
│   │   ├── migrate_appwrite_to_aws.py               # Legacy Appwrite -> AWS DynamoDB/S3 migrator
│   │   └── tests/
│   └── cctv_scanner/
│       ├── scanner.py                               # Frame sampler & Rekognition match runner
│       ├── demo_live_feed.py                        # Hackathon live feed (webcam / mobile / mp4)
│       └── tests/
├── police-portal/
│   ├── index.html                                   # Police Web Portal UI (Queue, Alerts, Live CCTV, Upload)
│   ├── app.js                                       # Live AWS API integration + webcam/video scanner
│   ├── styles.css
│   ├── config.example.js
│   └── start_portal.bat
├── local.properties.example
├── ROADMAP.md
└── README.md
```

---

## Setup & Deployment

### 1. Deploy AWS Serverless Backend (Optional if using shared endpoint)

```bash
cd backend/aws
sam build
sam deploy --guided
```

Note the stack outputs (`ApiEndpoint`, `UserPoolId`, `UserPoolClientId`).

### 2. Configure & Build Android App

1. Copy the template config file:
   ```bash
   cp local.properties.example local.properties
   ```
2. Fill in your AWS API Gateway & Cognito details inside `local.properties` (never commit `local.properties`):
   ```properties
   sdk.dir=C\:\\Users\\<user>\\AppData\\Local\\Android\\Sdk
   AWS_API_ENDPOINT=https://your-api-id.execute-api.ap-south-1.amazonaws.com
   AWS_REGION=ap-south-1
   AWS_COGNITO_USER_POOL_ID=ap-south-1_xxxxxxxxx
   AWS_COGNITO_CLIENT_ID=xxxxxxxxxxxxxxxxxxxxxxxxxx
   ADMIN_EMAIL=your_admin_email@example.com
   ```
3. Build & run unit tests:
   ```bash
   ./gradlew assembleDebug testDebugUnitTest
   ```
4. Open in Android Studio Hedgehog+ or install `app/build/outputs/apk/debug/app-debug.apk` on an Android device (API 24+).

### 3. Run Police Web Portal & Live CCTV Demo

1. Copy `police-portal/config.example.js` to `police-portal/config.js` and set `apiBaseUrl` to your API Gateway URL.
2. Launch the local portal:
   ```cmd
   cd police-portal
   start_portal.bat
   ```
   Open **Live CCTV Demo** tab to test with a **laptop webcam** or **`.mp4` video file**, OR run the Python CLI scanner with an IP Webcam smartphone stream:
   ```bash
   python backend/cctv_scanner/demo_live_feed.py --mobile-url http://<phone-ip>:8080/video
   # or --webcam 0 / --video sample.mp4
   ```

### 4. Run Backend Tests

```bash
python -m unittest discover -s backend/aws/tests -v
python -m unittest discover -s backend/cctv_scanner/tests -v
```

---

## Responsible Use & Privacy

- Only publicly accessible or authorized camera feeds are scanned in CCTV mode.
- Every automated face match goes to the **Police Review Queue** for human verification before action.
- Non-matching camera frames are discarded immediately without persistence.
- Family notifications and witness chats hide personal contact numbers until emergency calls are initiated explicitly.

---

## Developers

- **Ritesh Shinde** — Architecture, Android App, AWS Serverless Backend & Security  
  [LinkedIn](https://www.linkedin.com/in/ritesh--shinde/) | [GitHub](https://github.com/Ritesh-Shinde45)
- **Kishan Alladwar** — Data Science & ML Support

If HopeConnect helps your project or community initiative, please consider starring the repository!
