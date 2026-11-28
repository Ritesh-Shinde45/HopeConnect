import json
import os
import uuid

import boto3


def _get_s3():
    return boto3.client("s3")


def _response(status_code, body):
    return {
        "statusCode": status_code,
        "headers": {
            "Content-Type": "application/json",
            "Access-Control-Allow-Origin": "*",
        },
        "body": json.dumps(body),
    }


def lambda_handler(event, context=None):
    try:
        payload = json.loads(event.get("body") or "{}")
        folder = str(payload.get("folder") or "reports").strip("/")
        content_type = str(payload.get("contentType") or "image/jpeg")
        ext = "pdf" if "pdf" in content_type.lower() else "jpg"
        object_key = f"{folder}/{uuid.uuid4().hex}.{ext}"

        bucket = os.environ.get("MEDIA_BUCKET", "hopeconnect-media")
        s3 = _get_s3()

        upload_url = s3.generate_presigned_url(
            "put_object",
            Params={"Bucket": bucket, "Key": object_key, "ContentType": content_type},
            ExpiresIn=900,
        )
        view_url = s3.generate_presigned_url(
            "get_object",
            Params={"Bucket": bucket, "Key": object_key},
            ExpiresIn=86400,
        )
        return _response(200, {
            "bucket": bucket,
            "key": object_key,
            "uploadUrl": upload_url,
            "viewUrl": view_url,
        })
    except Exception as exc:
        return _response(500, {"error": str(exc)})
