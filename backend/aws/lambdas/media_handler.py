import os
import urllib.parse
import uuid

import boto3

from common import CORS_HEADERS, get_method, parse_body, response


def _get_s3():
    return boto3.client("s3")


def lambda_handler(event, context=None):
    method = get_method(event)
    if method == "OPTIONS":
        return response(200, {"ok": True})

    bucket = os.environ.get("MEDIA_BUCKET", "hopeconnect-media")
    query_params = event.get("queryStringParameters") or {}

    try:
        s3 = _get_s3()

        if method == "GET":
            object_key = (query_params.get("key") or "").strip().lstrip("/")
            if not object_key:
                return response(400, {"error": "key query parameter is required"})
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
            object_key = (query_params.get("key") or "").strip().lstrip("/")
            if not object_key:
                return response(400, {"error": "key query parameter is required"})
            s3.delete_object(Bucket=bucket, Key=object_key)
            return response(200, {"deleted": True, "key": object_key})

        payload = parse_body(event)
        folder = str(payload.get("folder") or "reports").strip("/")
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
        custom_key = str(payload.get("key") or "").strip().lstrip("/")
        object_key = custom_key or f"{folder}/{uuid.uuid4().hex}.{ext}"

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
        return response(500, {"error": str(exc)})
