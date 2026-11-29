#!/usr/bin/env python3
"""
HopeConnect Appwrite -> AWS Serverless Migration Utility (Zero third-party deps).

Migrates all collections (users, admins, reports, sightings, notifications,
chats, messages, helps, announcements) and Storage media files from Appwrite
to the deployed AWS backend (S3 + DynamoDB + Amazon Rekognition).

Usage:
  python backend/aws/migrate_appwrite_to_aws.py --appwrite-api-key YOUR_KEY
  python backend/aws/migrate_appwrite_to_aws.py --dry-run
"""

import argparse
import datetime
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request


COLLECTIONS = [
    ("users", "/auth/register"),
    ("admins", "/auth/register"),
    ("reports", "/cases"),
    ("sightings", "/sightings"),
    ("notifications", "/notifications"),
    ("helps", "/helps"),
    ("announcements", "/announcements"),
    ("chats", "/chats"),
    ("messages", None),  # Routed via /chats/{chatId}/messages
]

APPWRITE_FILE_RE = re.compile(
    r"/storage/buckets/([^/]+)/files/([^/]+)/(?:view|download|preview)"
)


def parse_local_properties(path):
    props = {}
    if not os.path.exists(path):
        return props
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip().replace("\\:", ":")
    return props


def iso_to_epoch_ms(iso_str):
    if not iso_str:
        return int(datetime.datetime.now(datetime.timezone.utc).timestamp() * 1000)
    try:
        cleaned = str(iso_str).replace("Z", "+00:00")
        dt = datetime.datetime.fromisoformat(cleaned)
        return int(dt.timestamp() * 1000)
    except Exception:
        return int(datetime.datetime.now(datetime.timezone.utc).timestamp() * 1000)


def http_json(method, url, headers=None, payload=None):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    merged_headers = {"User-Agent": "HopeConnect-AWS-Migrator/1.0 (okhttp/4.12.0)"}
    if headers:
        merged_headers.update(headers)
    req = urllib.request.Request(url, data=data, method=method, headers=merged_headers)
    if payload is not None and "Content-Type" not in req.headers:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            raw = resp.read().decode("utf-8")
            return resp.status, json.loads(raw) if raw else {}
    except urllib.error.HTTPError as err:
        raw = err.read().decode("utf-8", errors="ignore")
        try:
            body = json.loads(raw)
        except Exception:
            body = {"error": raw}
        return err.code, body


def http_bytes(method, url, headers=None, data=None, content_type=None):
    merged_headers = {"User-Agent": "HopeConnect-AWS-Migrator/1.0 (okhttp/4.12.0)"}
    if headers:
        merged_headers.update(headers)
    req = urllib.request.Request(url, data=data, method=method, headers=merged_headers)
    if content_type:
        req.add_header("Content-Type", content_type)
    with urllib.request.urlopen(req, timeout=60) as resp:
        return resp.status, resp.read(), resp.headers.get("Content-Type", "image/jpeg")


def fetch_appwrite_docs(endpoint, project_id, db_id, collection_id, api_key=""):
    docs = []
    offset = 0
    headers = {"X-Appwrite-Project": project_id}
    if api_key:
        headers["X-Appwrite-Key"] = api_key

    while True:
        q = urllib.parse.urlencode([("queries[]", f'{{"method":"limit","values":[100]}}'),
                                    ("queries[]", f'{{"method":"offset","values":[{offset}]}}')])
        url = f"{endpoint}/databases/{db_id}/collections/{collection_id}/documents?{q}"
        status, body = http_json("GET", url, headers=headers)
        if status == 404:
            return []
        if status >= 400:
            # Retry without JSON queries if older Appwrite syntax is rejected
            simple_url = f"{endpoint}/databases/{db_id}/collections/{collection_id}/documents"
            status2, body2 = http_json("GET", simple_url, headers=headers)
            if status2 == 404:
                return []
            if status2 >= 400:
                raise RuntimeError(
                    f"Appwrite fetch failed for '{collection_id}' (HTTP {status2}): {body2}"
                )
            docs.extend(body2.get("documents", []))
            break

        batch = body.get("documents", [])
        docs.extend(batch)
        if len(batch) < 100:
            break
        offset += len(batch)
    return docs


def extract_bucket_and_file(value, default_bucket):
    if not value:
        return None
    s = str(value).strip()
    m = APPWRITE_FILE_RE.search(s)
    if m:
        return m.group(1), m.group(2)
    if s.startswith("http://") or s.startswith("https://"):
        return None
    if re.fullmatch(r"[A-Za-z0-9._-]{8,64}", s) and default_bucket:
        return default_bucket, s
    return None


class MediaMigrator:
    def __init__(self, appwrite_endpoint, project_id, api_key, aws_endpoint, dry_run=False):
        self.appwrite_endpoint = appwrite_endpoint.rstrip("/")
        self.project_id = project_id
        self.api_key = api_key
        self.aws_endpoint = aws_endpoint.rstrip("/")
        self.dry_run = dry_run
        self.cache = {}

    def migrate_ref(self, value, default_bucket, folder="migrated"):
        parsed = extract_bucket_and_file(value, default_bucket)
        if not parsed:
            return value, None
        bucket_id, file_id = parsed
        cache_key = f"{bucket_id}:{file_id}"
        if cache_key in self.cache:
            return self.cache[cache_key]

        target_key = f"{folder}/{bucket_id}_{file_id}.jpg"
        if self.dry_run:
            fake_url = f"{self.aws_endpoint}/media/view?key={urllib.parse.quote(target_key, safe='/')}"
            self.cache[cache_key] = (fake_url, target_key)
            return fake_url, target_key

        headers = {"X-Appwrite-Project": self.project_id}
        if self.api_key:
            headers["X-Appwrite-Key"] = self.api_key
        q_proj = f"?project={urllib.parse.quote(self.project_id)}"
        src_url = f"{self.appwrite_endpoint}/storage/buckets/{bucket_id}/files/{file_id}/download{q_proj}"
        view_src = f"{self.appwrite_endpoint}/storage/buckets/{bucket_id}/files/{file_id}/view{q_proj}"
        try:
            _, file_bytes, content_type = http_bytes("GET", src_url, headers=headers)
        except Exception:
            try:
                _, file_bytes, content_type = http_bytes("GET", view_src, headers=headers)
            except Exception as exc:
                print(f"[WARN] Media {bucket_id}/{file_id} unavailable ({exc}); skipping upload.")
                self.cache[cache_key] = (value, None)
                return value, None

        ext = "pdf" if "pdf" in content_type.lower() else ("png" if "png" in content_type.lower() else "jpg")
        target_key = f"{folder}/{bucket_id}_{file_id}.{ext}"
        st, presign = http_json(
            "POST",
            f"{self.aws_endpoint}/media/presign",
            payload={"folder": folder, "contentType": content_type, "key": target_key},
        )
        if st >= 400:
            raise RuntimeError(f"AWS presign failed: {presign}")

        http_bytes("PUT", presign["uploadUrl"], data=file_bytes, content_type=content_type)
        result = (presign["viewUrl"], presign["key"])
        self.cache[cache_key] = result
        return result


def map_document(collection, doc, media_migrator, report_bucket, users_bucket, chat_bucket):
    doc_id = doc.get("$id")
    created_ms = iso_to_epoch_ms(doc.get("$createdAt"))

    if collection in {"users", "admins"}:
        photo_raw = doc.get("photoId") or doc.get("profilePhotoUrl") or doc.get("photoUrl") or doc.get("avatarId") or ""
        photo_url, photo_key = media_migrator.migrate_ref(photo_raw, users_bucket, folder="users")
        status_val = str(doc.get("status") or ("blocked" if doc.get("isBlocked") else "active"))
        is_blocked = bool(doc.get("isBlocked") or doc.get("blocked") or status_val.lower() == "suspended")
        return {
            "userId": doc_id,
            "name": doc.get("name") or doc.get("fullName") or "HopeConnect User",
            "username": str(doc.get("username") or ""),
            "email": (doc.get("email") or f"{doc_id}@migrated.hopeconnect.local").lower(),
            "phone": str(doc.get("mobile") or doc.get("phone") or ""),
            "mobile": str(doc.get("mobile") or doc.get("phone") or ""),
            "role": "admin" if collection == "admins" else str(doc.get("role") or "user").lower(),
            "profilePhotoUrl": photo_url or "",
            "photoId": photo_key or photo_url or "",
            "location": str(doc.get("address") or doc.get("location") or ""),
            "address": str(doc.get("address") or doc.get("location") or ""),
            "bio": str(doc.get("bio") or ""),
            "status": status_val,
            "isBlocked": is_blocked,
            "helpsCount": int(doc.get("helpsCount") or 0),
            "reportsCount": int(doc.get("reportsCount") or 0),
            "migrated": True,
            "password": str(doc.get("password") or ""),
            "createdAt": created_ms,
        }

    if collection == "reports":
        raw_photos = doc.get("photoUrls") or doc.get("photoIds") or doc.get("imageUrls") or []
        if isinstance(raw_photos, str):
            raw_photos = [raw_photos] if raw_photos else []
        if not raw_photos and doc.get("photoUrl"):
            raw_photos = [doc["photoUrl"]]
        if not raw_photos and doc.get("photoId"):
            raw_photos = [doc["photoId"]]

        migrated_urls = []
        s3_keys = []
        for ref in raw_photos:
            m_url, m_key = media_migrator.migrate_ref(ref, report_bucket, folder="reports")
            if m_url:
                migrated_urls.append(m_url)
            if m_key:
                s3_keys.append(m_key)

        doc_url_raw = doc.get("documentUrl") or ""
        migrated_doc_url, _ = media_migrator.migrate_ref(doc_url_raw, report_bucket, folder="documents")

        item = {
            "reportId": doc_id,
            "name": doc.get("name") or "Unknown",
            "age": int(doc.get("age") or 0),
            "gender": str(doc.get("gender") or ""),
            "missingSince": str(doc.get("missingSince") or doc.get("lastSeen") or ""),
            "lastSeenLocation": str(doc.get("lastSeenLocation") or doc.get("location") or ""),
            "contact": str(doc.get("contact") or ""),
            "emergencyContact1": str(doc.get("emergencyContact1") or doc.get("contact") or ""),
            "emergencyContact2": str(doc.get("emergencyContact2") or ""),
            "emergencyContact3": str(doc.get("emergencyContact3") or ""),
            "description": str(doc.get("description") or ""),
            "photoUrls": migrated_urls,
            "photoIds": migrated_urls,
            "photoUrl": migrated_urls[0] if migrated_urls else "",
            "documentUrl": migrated_doc_url or "",
            "userId": str(doc.get("userId") or doc.get("reportedBy") or ""),
            "reportedBy": str(doc.get("reportedBy") or doc.get("userId") or ""),
            "reporterName": str(doc.get("reporterName") or ""),
            "locationLat": str(doc.get("locationLat") or ""),
            "locationLng": str(doc.get("locationLng") or ""),
            "status": str(doc.get("status") or "pending").lower(),
            "createdAt": created_ms,
            "_s3Keys": s3_keys,
        }
        return item

    if collection == "sightings":
        photo_url, _ = media_migrator.migrate_ref(doc.get("photoUrl") or doc.get("photoId") or "", report_bucket, "sightings")
        return {**{k: v for k, v in doc.items() if not k.startswith("$")},
                "sightingId": doc_id, "photoUrl": photo_url or "", "createdAt": created_ms}

    if collection == "notifications":
        return {**{k: v for k, v in doc.items() if not k.startswith("$")},
                "notificationId": doc_id, "createdAt": created_ms}

    if collection == "helps":
        return {**{k: v for k, v in doc.items() if not k.startswith("$")},
                "helpId": doc_id, "createdAt": created_ms}

    if collection == "announcements":
        return {**{k: v for k, v in doc.items() if not k.startswith("$")},
                "announcementId": doc_id, "createdAt": created_ms}

    if collection == "chats":
        return {**{k: v for k, v in doc.items() if not k.startswith("$")},
                "chatId": doc_id, "createdAt": created_ms}

    if collection == "messages":
        img_url, _ = media_migrator.migrate_ref(doc.get("imageUrl") or doc.get("imageId") or "", chat_bucket, "chats")
        return {**{k: v for k, v in doc.items() if not k.startswith("$")},
                "messageId": doc_id, "imageUrl": img_url or "", "createdAt": created_ms}

    return doc


def run_migration(args):
    props = parse_local_properties(args.local_properties)
    appwrite_endpoint = (args.appwrite_endpoint or "https://cloud.appwrite.io/v1").rstrip("/")
    project_id = args.appwrite_project_id or props.get("APPWRITE_PROJECT_ID", "")
    db_id = args.appwrite_db_id or props.get("APPWRITE_DB_ID", "")
    report_bucket = props.get("APPWRITE_REPORT_BUCKET_ID", "")
    users_bucket = props.get("APPWRITE_USERS_BUCKET_ID", report_bucket)
    chat_bucket = props.get("APPWRITE_CHAT_BUCKET_ID", report_bucket)
    aws_endpoint = (args.aws_endpoint or props.get("AWS_API_ENDPOINT", "")).rstrip("/")
    api_key = args.appwrite_api_key or os.environ.get("APPWRITE_API_KEY", "")

    if not project_id or not db_id or not aws_endpoint:
        raise SystemExit(
            "Missing APPWRITE_PROJECT_ID, APPWRITE_DB_ID, or AWS_API_ENDPOINT (pass flags or configure local.properties)."
        )

    migrator = MediaMigrator(appwrite_endpoint, project_id, api_key, aws_endpoint, dry_run=args.dry_run)
    summary = {}

    for col, route in COLLECTIONS:
        try:
            docs = fetch_appwrite_docs(appwrite_endpoint, project_id, db_id, col, api_key=api_key)
        except Exception as exc:
            print(f"[WARN] Skipping collection '{col}': {exc}")
            summary[col] = {"fetched": 0, "migrated": 0, "error": str(exc)}
            continue

        migrated_count = 0
        for doc in docs:
            payload = map_document(col, doc, migrator, report_bucket, users_bucket, chat_bucket)
            s3_keys = payload.pop("_s3Keys", [])

            target_route = route
            if col == "messages":
                chat_id = str(payload.get("chatId") or "").strip()
                if not chat_id:
                    continue
                target_route = f"/chats/{urllib.parse.quote(chat_id)}/messages"

            if not args.dry_run:
                status, resp = http_json("POST", f"{aws_endpoint}{target_route}", payload=payload)
                if status in (200, 201, 409):
                    migrated_count += 1
                    if col == "reports" and s3_keys and payload.get("status") == "active" and not args.skip_rekognition:
                        http_json("POST", f"{aws_endpoint}/ai/index", payload={
                            "reportId": payload["reportId"],
                            "s3Key": s3_keys[0],
                        })
                else:
                    print(f"[WARN] Failed {col}/{doc.get('$id')}: HTTP {status} {resp}")
            else:
                migrated_count += 1

        summary[col] = {"fetched": len(docs), "migrated": migrated_count}
        print(f"[OK] {col}: fetched={len(docs)}, migrated={migrated_count}")

    print("\nMigration Summary:")
    print(json.dumps(summary, indent=2))
    return summary


def main():
    parser = argparse.ArgumentParser(description="Migrate HopeConnect data from Appwrite to AWS")
    parser.add_argument("--local-properties", default="local.properties")
    parser.add_argument("--appwrite-endpoint", default="https://cloud.appwrite.io/v1")
    parser.add_argument("--appwrite-project-id", default="")
    parser.add_argument("--appwrite-db-id", default="")
    parser.add_argument("--appwrite-api-key", default="")
    parser.add_argument("--aws-endpoint", default="")
    parser.add_argument("--skip-rekognition", action="store_true")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    run_migration(args)


if __name__ == "__main__":
    main()
