import os
import secrets
import time
import uuid

import boto3
from boto3.dynamodb.conditions import Key

from common import (
    coerce_int,
    get_method,
    get_path,
    hash_password,
    parse_body,
    response,
    safe_error_response,
    sanitize_user,
    verify_password,
)

ALLOWED_USER_UPDATES = {
    "name", "email", "phone", "mobile", "username", "location", "address",
    "bio", "profilePhotoUrl", "photoId", "isBlocked", "blocked",
    "status", "role", "fcmToken", "helpsCount", "reportsCount", "emailVerified",
}


def _get_table():
    return boto3.resource("dynamodb").Table(os.environ.get("USERS_TABLE", "HopeConnectUsers-dev"))


def _get_cognito():
    return boto3.client("cognito-idp")


def _find_by_email(table, email):
    if not email:
        return None
    res = table.query(
        IndexName="EmailIndex",
        KeyConditionExpression=Key("email").eq(email.lower().strip()),
        Limit=1,
    )
    items = res.get("Items", [])
    return items[0] if items else None


def _find_by_phone(table, phone):
    if not phone:
        return None
    res = table.query(
        IndexName="PhoneIndex",
        KeyConditionExpression=Key("phone").eq(phone.strip()),
        Limit=1,
    )
    items = res.get("Items", [])
    return items[0] if items else None


def _find_by_username(table, username):
    if not username:
        return None
    target = username.strip().lower()
    items = table.scan(Limit=250).get("Items", [])
    for item in items:
        if str(item.get("username") or "").strip().lower() == target:
            return item
    return None


def lambda_handler(event, context=None):
    method = get_method(event)
    if method == "OPTIONS":
        return response(200, {"ok": True})

    path = get_path(event).lower()
    path_params = event.get("pathParameters") or {}
    query_params = event.get("queryStringParameters") or {}

    try:
        table = _get_table()

        if path.endswith("/auth/send-otp") and method == "POST":
            payload = parse_body(event)
            email = str(payload.get("email") or "").strip().lower()
            name = str(payload.get("name") or "HopeConnect User").strip() or "HopeConnect User"
            if not email or "@" not in email:
                return response(400, {"error": "Valid email address is required"})

            client_id = os.environ.get("COGNITO_CLIENT_ID", "").strip()
            pool_id = os.environ.get("COGNITO_USER_POOL_ID", "").strip()
            if not client_id or not pool_id:
                return response(500, {"error": "Cognito OTP is not configured"})

            cognito = _get_cognito()
            temp_pw = f"Hc@{secrets.token_hex(6)}9A!"
            try:
                cognito.sign_up(
                    ClientId=client_id,
                    Username=email,
                    Password=temp_pw,
                    UserAttributes=[
                        {"Name": "email", "Value": email},
                        {"Name": "name", "Value": name},
                    ],
                )
                return response(200, {"sent": True, "flow": "signup", "message": f"6-digit OTP sent to {email}"})
            except Exception as exc:
                err_name = exc.__class__.__name__
                err_msg = str(exc)
                if "UsernameExists" in err_name or "already exists" in err_msg.lower():
                    info = cognito.admin_get_user(UserPoolId=pool_id, Username=email)
                    status = info.get("UserStatus", "")
                    if status == "UNCONFIRMED":
                        cognito.resend_confirmation_code(ClientId=client_id, Username=email)
                        return response(200, {"sent": True, "flow": "signup", "message": f"Verification OTP resent to {email}"})
                    cognito.forgot_password(ClientId=client_id, Username=email)
                    return response(200, {"sent": True, "flow": "recovery", "message": f"6-digit verification OTP sent to {email}"})
                return response(400, {"error": err_msg})

        if path.endswith("/auth/verify-otp") and method == "POST":
            payload = parse_body(event)
            email = str(payload.get("email") or "").strip().lower()
            code = str(payload.get("code") or "").strip()
            new_password = str(payload.get("newPassword") or "")
            if not email or not code:
                return response(400, {"error": "email and 6-digit code are required"})

            client_id = os.environ.get("COGNITO_CLIENT_ID", "").strip()
            if not client_id:
                return response(500, {"error": "Cognito OTP is not configured"})

            cognito = _get_cognito()
            verified_flow = "signup"
            try:
                if new_password:
                    if len(new_password) < 8:
                        return response(400, {"error": "New password must be at least 8 characters"})
                    cognito.confirm_forgot_password(
                        ClientId=client_id,
                        Username=email,
                        ConfirmationCode=code,
                        Password=f"{new_password}Hc@9!",
                    )
                    verified_flow = "recovery"
                else:
                    cognito.confirm_sign_up(
                        ClientId=client_id,
                        Username=email,
                        ConfirmationCode=code,
                    )
            except Exception as exc:
                return response(400, {"error": f"OTP verification failed: {exc}"})

            existing = _find_by_email(table, email)
            if existing:
                uid = existing["userId"]
                if new_password:
                    table.update_item(
                        Key={"userId": uid},
                        UpdateExpression="SET emailVerified = :ev, passwordHash = :ph, updatedAt = :u",
                        ExpressionAttributeValues={
                            ":ev": True,
                            ":ph": hash_password(new_password),
                            ":u": int(time.time() * 1000),
                        },
                    )
                else:
                    table.update_item(
                        Key={"userId": uid},
                        UpdateExpression="SET emailVerified = :ev, updatedAt = :u",
                        ExpressionAttributeValues={":ev": True, ":u": int(time.time() * 1000)},
                    )
            return response(200, {"verified": True, "flow": verified_flow, "email": email})

        if path.endswith("/auth/register") and method == "POST":
            payload = parse_body(event)
            name = str(payload.get("name") or "").strip()
            email = str(payload.get("email") or "").strip().lower()
            phone = str(payload.get("phone") or payload.get("mobile") or "").strip()
            username = str(payload.get("username") or "").strip()
            migrated = bool(payload.get("migrated"))
            password = str(payload.get("password") or (secrets.token_hex(16) if migrated else ""))
            role = str(payload.get("role") or "user").strip().lower()

            if not name or not email or not password:
                return response(400, {"error": "name, email, and password are required"})

            if _find_by_email(table, email):
                if migrated:
                    existing = _find_by_email(table, email)
                    return response(200, {"user": sanitize_user(existing), "migrated": True})
                return response(409, {"error": "An account with this email already exists"})
            if not migrated and phone and _find_by_phone(table, phone):
                return response(409, {"error": "An account with this phone number already exists"})
            if not migrated and username and _find_by_username(table, username):
                return response(409, {"error": "Username already taken"})

            user_id = str(payload.get("userId") or "").strip() or uuid.uuid4().hex[:20]
            now_ms = coerce_int(payload.get("createdAt"), int(time.time() * 1000))
            stored_pw_hash = (
                password
                if migrated and (password.startswith("pbkdf2_sha256$") or "$" in password)
                else hash_password(password)
            )
            # Never trust arbitrary "police" or "admin" self-escalation on public signup
            admin_email = os.environ.get("ADMIN_EMAIL", "").strip().lower()
            if migrated and role in {"user", "admin", "police"}:
                safe_role = role
            elif role == "admin" and admin_email and email == admin_email:
                safe_role = "admin"
            else:
                safe_role = "user"

            item = {
                "userId": user_id,
                "name": name,
                "username": username,
                "email": email,
                "phone": phone,
                "mobile": phone,
                "role": safe_role,
                "profilePhotoUrl": str(payload.get("profilePhotoUrl") or payload.get("photoUrl") or ""),
                "photoId": str(payload.get("photoId") or ""),
                "location": str(payload.get("location") or payload.get("address") or ""),
                "address": str(payload.get("address") or payload.get("location") or ""),
                "bio": str(payload.get("bio") or ""),
                "isBlocked": bool(payload.get("isBlocked") or False),
                "blocked": bool(payload.get("blocked") or payload.get("isBlocked") or False),
                "status": str(payload.get("status") or ("blocked" if payload.get("isBlocked") else "active")),
                "helpsCount": coerce_int(payload.get("helpsCount"), 0),
                "reportsCount": coerce_int(payload.get("reportsCount"), 0),
                "passwordHash": stored_pw_hash,
                "createdAt": now_ms,
                "updatedAt": now_ms,
            }
            table.put_item(Item=item)
            return response(201, {"user": sanitize_user(item), "token": secrets.token_urlsafe(32)})

        if path.endswith("/auth/login") and method == "POST":
            payload = parse_body(event)
            identifier = str(payload.get("identifier") or "").strip()
            email = str(payload.get("email") or "").strip().lower()
            phone = str(payload.get("phone") or "").strip()
            username = str(payload.get("username") or "").strip()
            password = str(payload.get("password") or "")
            required_role = str(payload.get("role") or "").strip().lower()

            user = None
            if email:
                user = _find_by_email(table, email)
            elif phone:
                user = _find_by_phone(table, phone)
            elif username:
                user = _find_by_username(table, username)
            elif identifier:
                if "@" in identifier:
                    user = _find_by_email(table, identifier.lower())
                else:
                    user = _find_by_username(table, identifier) or _find_by_phone(table, identifier)

            if not user or not verify_password(password, user.get("passwordHash") or user.get("password")):
                return response(401, {"error": "Invalid credentials"})

            if user.get("isBlocked") or user.get("blocked"):
                return response(403, {"error": "Your account has been suspended by an administrator"})

            user_role = str(user.get("role") or "user").lower()
            if required_role == "admin" and user_role != "admin":
                return response(403, {"error": "No admin privileges associated with this account"})

            # Upgrade legacy non-PBKDF2 password hashes to PBKDF2-SHA256 on successful login
            existing_hash = str(user.get("passwordHash") or user.get("password") or "")
            if not existing_hash.startswith("pbkdf2_sha256$") and password:
                try:
                    table.update_item(
                        Key={"userId": user["userId"]},
                        UpdateExpression="SET passwordHash = :ph, updatedAt = :u REMOVE password",
                        ExpressionAttributeValues={
                            ":ph": hash_password(password),
                            ":u": int(time.time() * 1000),
                        },
                    )
                except Exception:
                    pass

            return response(200, {"user": sanitize_user(user), "token": secrets.token_urlsafe(32)})

        if path.endswith("/auth/google") and method == "POST":
            payload = parse_body(event)
            email = str(payload.get("email") or "").strip().lower()
            name = str(payload.get("name") or "HopeConnect User").strip()
            photo = str(payload.get("profilePhotoUrl") or payload.get("photoUrl") or "")
            if not email:
                return response(400, {"error": "email is required"})

            existing = _find_by_email(table, email)
            if existing:
                if existing.get("isBlocked") or existing.get("blocked"):
                    return response(403, {"error": "Your account has been suspended by an administrator"})
                return response(200, {"user": sanitize_user(existing), "token": secrets.token_urlsafe(32)})

            now_ms = int(time.time() * 1000)
            item = {
                "userId": str(payload.get("userId") or "").strip() or uuid.uuid4().hex[:20],
                "name": name,
                "email": email,
                "phone": str(payload.get("phone") or ""),
                "role": "user",
                "profilePhotoUrl": photo,
                "location": "",
                "isBlocked": False,
                "blocked": False,
                "helpsCount": 0,
                "reportsCount": 0,
                "passwordHash": hash_password(secrets.token_hex(16)),
                "createdAt": now_ms,
                "updatedAt": now_ms,
            }
            table.put_item(Item=item)
            return response(201, {"user": sanitize_user(item), "token": secrets.token_urlsafe(32)})

        if path.endswith("/auth/change-password") and method == "POST":
            payload = parse_body(event)
            user_id = str(payload.get("userId") or "").strip()
            old_pw = str(payload.get("oldPassword") or "")
            new_pw = str(payload.get("newPassword") or "")
            if not user_id or not old_pw or len(new_pw) < 6:
                return response(400, {"error": "userId, oldPassword, and newPassword (>=6 chars) required"})

            user = table.get_item(Key={"userId": user_id}).get("Item")
            if not user or not verify_password(old_pw, user.get("passwordHash") or user.get("password")):
                return response(401, {"error": "Current password is incorrect"})

            table.update_item(
                Key={"userId": user_id},
                UpdateExpression="SET passwordHash = :ph, updatedAt = :u",
                ExpressionAttributeValues={":ph": hash_password(new_pw), ":u": int(time.time() * 1000)},
            )
            return response(200, {"updated": True})

        if method == "GET":
            user_id = path_params.get("id")
            if user_id:
                item = table.get_item(Key={"userId": user_id}).get("Item")
                if not item:
                    return response(404, {"error": "User not found"})
                return response(200, {"user": sanitize_user(item)})

            email = (query_params.get("email") or "").strip().lower()
            phone = (query_params.get("phone") or "").strip()
            if email:
                found = _find_by_email(table, email)
                users = [sanitize_user(found)] if found else []
                return response(200, {"users": users, "count": len(users)})
            if phone:
                found = _find_by_phone(table, phone)
                users = [sanitize_user(found)] if found else []
                return response(200, {"users": users, "count": len(users)})

            limit = max(1, min(coerce_int(query_params.get("limit"), 100), 250))
            role_filter = (query_params.get("role") or "").strip().lower()
            q = (query_params.get("q") or "").strip().lower()
            res = table.scan(Limit=limit)
            items = [sanitize_user(u) for u in res.get("Items", [])]
            if role_filter:
                items = [u for u in items if str(u.get("role") or "user").lower() == role_filter]
            if q:
                items = [
                    u for u in items
                    if q in str(u.get("name") or "").lower()
                    or q in str(u.get("email") or "").lower()
                    or q in str(u.get("phone") or "").lower()
                ]
            items.sort(key=lambda u: coerce_int(u.get("createdAt"), 0), reverse=True)
            return response(200, {"users": items, "count": len(items)})

        if method == "PATCH":
            user_id = path_params.get("id")
            if not user_id:
                return response(400, {"error": "Missing user id"})
            payload = parse_body(event)
            updates = {k: v for k, v in payload.items() if k in ALLOWED_USER_UPDATES}
            if "isBlocked" in updates:
                updates["blocked"] = bool(updates["isBlocked"])
            elif "blocked" in updates:
                updates["isBlocked"] = bool(updates["blocked"])
            if not updates:
                return response(400, {"error": "No valid user fields provided"})

            updates["updatedAt"] = int(time.time() * 1000)
            expr_parts, expr_names, expr_values = [], {}, {}
            for idx, (field, value) in enumerate(updates.items()):
                nk, vk = f"#f{idx}", f":v{idx}"
                expr_names[nk] = field
                expr_values[vk] = value
                expr_parts.append(f"{nk} = {vk}")
            table.update_item(
                Key={"userId": user_id},
                UpdateExpression="SET " + ", ".join(expr_parts),
                ExpressionAttributeNames=expr_names,
                ExpressionAttributeValues=expr_values,
            )
            return response(200, {"userId": user_id, "updated": updates})

        return response(405, {"error": f"Unsupported method {method}"})
    except Exception as exc:
        return safe_error_response("auth_handler", exc)
