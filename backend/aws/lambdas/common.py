import hashlib
import hmac
import json
import logging
import os
import secrets
from decimal import Decimal

import boto3

logger = logging.getLogger("hopeconnect")
if not logger.handlers:
    logging.basicConfig(level=logging.INFO)

CORS_HEADERS = {
    "Content-Type": "application/json",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, PUT, PATCH, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization, X-Api-Key",
}


def json_default(obj):
    if isinstance(obj, Decimal):
        return int(obj) if obj % 1 == 0 else float(obj)
    if isinstance(obj, set):
        return list(obj)
    raise TypeError(f"Object of type {type(obj)} is not JSON serializable")


def response(status_code, body=None, extra_headers=None):
    headers = dict(CORS_HEADERS)
    if extra_headers:
        headers.update(extra_headers)
    return {
        "statusCode": status_code,
        "headers": headers,
        "body": "" if body is None else json.dumps(body, default=json_default),
    }


def get_method(event):
    return (
        event.get("requestContext", {}).get("http", {}).get("method")
        or event.get("httpMethod")
        or ""
    ).upper()


def get_path(event):
    return (
        event.get("rawPath")
        or event.get("requestContext", {}).get("http", {}).get("path")
        or event.get("path")
        or ""
    )


def parse_body(event):
    raw = event.get("body")
    if not raw:
        return {}
    if isinstance(raw, dict):
        return raw
    if event.get("isBase64Encoded"):
        import base64
        raw = base64.b64decode(raw).decode("utf-8")
    return json.loads(raw)


def dynamo_table(env_key, default_name):
    return boto3.resource("dynamodb").Table(os.environ.get(env_key, default_name))


def hash_password(password, salt=None):
    if salt is None:
        salt = secrets.token_hex(16)
    dk = hashlib.pbkdf2_hmac(
        "sha256",
        password.encode("utf-8"),
        salt.encode("utf-8"),
        100_000,
    ).hex()
    return f"pbkdf2_sha256${salt}${dk}"


def verify_password(password, stored_hash):
    if not stored_hash:
        return False
    stored = str(stored_hash)
    if stored.startswith("pbkdf2_sha256$"):
        parts = stored.split("$", 2)
        if len(parts) != 3:
            return False
        _, salt, expected = parts
        candidate = hash_password(password, salt).split("$", 2)[2]
        return hmac.compare_digest(candidate, expected)
    # Appwrite-era Android SHA-256 format: "<base64_salt>$<sha256_hex>"
    if "$" in stored:
        salt, expected_hex = stored.split("$", 1)
        digest = hashlib.sha256((salt + password).encode("utf-8")).hexdigest()
        return hmac.compare_digest(digest, expected_hex)
    return hmac.compare_digest(str(password), stored)


def sanitize_user(item):
    if not item:
        return None
    out = dict(item)
    out.pop("passwordHash", None)
    out.pop("password", None)
    return out


def safe_error_response(tag, exc, status_code=500):
    """Logs internal details server-side without leaking stack/AWS internals to callers."""
    logger.exception("[%s] Unhandled error: %s", tag, exc)
    return response(status_code, {"error": "Internal server error"})


def coerce_int(val, default=0):
    try:
        return int(val)
    except (TypeError, ValueError):
        return default
