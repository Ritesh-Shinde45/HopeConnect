import os
import posixpath
import urllib.parse
import uuid

import boto3

from common import CORS_HEADERS, get_method, parse_body, response, safe_error_response

ALLOWED_MEDIA_PREFIXES = ("reports/", "users/", "chats/", "documents/")


def _get_s3():
    return boto3.client("s3")


def _sanitize_key(raw_key):
    if not raw_key:
        return None
    cleaned = str(raw_key).strip().replace("\\", "/").lstrip("/")
    if not cleaned or ".." in cleaned.split("/") or "\x00" in cleaned:
        return None
    norm = posixpath.normpath(cleaned)
    if norm.startswith("../") or norm == ".." or norm.startswith("/"):
        return None
    if not any(norm.startswith(prefix) for prefix in ALLOWED_MEDIA_PREFIXES):
        return None
    return norm


def _sanitize_folder(raw_folder):
    folder = str(raw_folder or "reports").strip().replace("\\", "/").strip("/")
    if folder not in {p.rstrip("/") for p in ALLOWED_MEDIA_PREFIXES}:
        return None
    return folder


def lambda_handler(event, context=None):
    method = get_method(event)
    if method == "OPTIONS":
        return response(200, {"ok": True})

    bucket = os.environ.get("MEDIA_BUCKET", "hopeconnect-media")
    query_params = event.get("queryStringParameters") or {}

    try:
        s3 = _get_s3()

        if method == "GET":
            object_key = _sanitize_key(query_params.get("key"))
            if not object_key:
                return response(400, {"error": "Valid key query parameter is required"})
            get_url = s3.generate_presigned_url(
                "get_object",
                Params={"Bucket": bucket, "Key": object_key},
                ExpiresIn=3600,
            )
            headers = dict(CORS_HEADERS)
            headers["Location"] = get_url
            headers["Cache-Control"] = "public, max-age=1800"
            return {
                "statusCode": 302,
                "headers": headers,
                "body": "",
            }

        if method == "DELETE":
            object_key = _sanitize_key(query_params.get("key"))
            if not object_key:
                return response(400, {"error": "Valid key query parameter is required"})
            s3.delete_object(Bucket=bucket, Key=object_key)
            return response(200, {"deleted": True, "key": object_key})

        payload = parse_body(event)
        folder = _sanitize_folder(payload.get("folder"))
        if not folder:
            return response(400, {"error": "Invalid media folder"})
        content_type = str(payload.get("contentType") or "image/jpeg")
        lower_ct = content_type.lower()
        if "pdf" in lower_ct:
            ext = "pdf"
        elif "png" in lower_ct:
            ext = "png"
        elif "webp" in lower_ct:
            ext = "webp"
        else:
            ext = "jpg"
        custom_raw = payload.get("key")
        if custom_raw:
            object_key = _sanitize_key(custom_raw)
            if not object_key:
                return response(400, {"error": "Invalid custom object key"})
        else:
            object_key = f"{folder}/{uuid.uuid4().hex}.{ext}"

        upload_url = s3.generate_presigned_url(
            "put_object",
            Params={"Bucket": bucket, "Key": object_key, "ContentType": content_type},
            ExpiresIn=900,
        )
        presigned_get_url = s3.generate_presigned_url(
            "get_object",
            Params={"Bucket": bucket, "Key": object_key},
            ExpiresIn=86400,
        )

        req_ctx = event.get("requestContext") or {}
        domain_name = req_ctx.get("domainName") or (req_ctx.get("http") or {}).get("domainName")
        stage = req_ctx.get("stage")
        if domain_name:
            stage_prefix = f"/{stage}" if stage and stage != "$default" else ""
            permanent_view_url = (
                f"https://{domain_name}{stage_prefix}/media/view?key="
                + urllib.parse.quote(object_key, safe="/")
            )
        else:
            permanent_view_url = presigned_get_url

        return response(200, {
            "bucket": bucket,
            "key": object_key,
            "uploadUrl": upload_url,
            "viewUrl": permanent_view_url,
            "presignedGetUrl": presigned_get_url,
        })
    except Exception as exc:
        return safe_error_response("media_handler", exc)
