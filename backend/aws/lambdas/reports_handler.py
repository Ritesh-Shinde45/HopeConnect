import os
import time
import uuid

import boto3
from boto3.dynamodb.conditions import Key

from common import coerce_int, get_method, parse_body, response, safe_error_response

ALLOWED_STATUSES = {"pending", "active", "found", "resolved", "fake", "rejected", "closed"}
ALLOWED_UPDATE_FIELDS = {
    "status", "name", "age", "gender", "missingSince", "lastSeen",
    "lastSeenLocation", "location", "locationLat", "locationLng",
    "contact", "emergencyContact1", "description", "photoUrls",
    "photoIds", "photoUrl", "firNumber", "policeStation", "caseSource",
    "isPublic", "resolvedByUserId", "resolvedByName", "helpId", "embedding",
}


def _get_table():
    dynamodb = boto3.resource("dynamodb")
    return dynamodb.Table(os.environ.get("REPORTS_TABLE", "HopeConnectReports-dev"))


def _get_sns():
    return boto3.client("sns")


def _matches_filters(item, query_params):
    user_id = (query_params.get("userId") or "").strip()
    if user_id and str(item.get("userId") or "") != user_id:
        return False
    gender = (query_params.get("gender") or "").strip().lower()
    if gender and gender != "all" and str(item.get("gender") or "").strip().lower() != gender:
        return False
    q = (query_params.get("q") or "").strip().lower()
    if q:
        haystack = " ".join([
            str(item.get("name") or ""),
            str(item.get("description") or ""),
            str(item.get("lastSeenLocation") or ""),
            str(item.get("location") or ""),
            str(item.get("firNumber") or ""),
            str(item.get("policeStation") or ""),
        ]).lower()
        if q not in haystack:
            return False
    return True


def lambda_handler(event, context=None):
    method = get_method(event)
    if method == "OPTIONS":
        return response(200, {"ok": True})

    route_key = event.get("routeKey") or ""
    path_params = event.get("pathParameters") or {}
    query_params = event.get("queryStringParameters") or {}

    try:
        table = _get_table()

        if method == "GET":
            report_id = path_params.get("id")
            if report_id:
                res = table.get_item(Key={"reportId": report_id})
                item = res.get("Item")
                if not item:
                    return response(404, {"error": "Case not found"})
                return response(200, {"case": item})

            status = (query_params.get("status") or "all").strip().lower()
            limit = max(1, min(coerce_int(query_params.get("limit"), 50), 200))

            if status and status != "all":
                res = table.query(
                    IndexName="StatusCreatedAtIndex",
                    KeyConditionExpression=Key("status").eq(status),
                    ScanIndexForward=False,
                    Limit=limit,
                )
                items = res.get("Items", [])
            else:
                res = table.scan(Limit=limit)
                items = sorted(
                    res.get("Items", []),
                    key=lambda x: coerce_int(x.get("createdAt"), 0),
                    reverse=True,
                )

            items = [it for it in items if _matches_filters(it, query_params)]
            return response(200, {"cases": items, "count": len(items)})

        if method == "POST":
            payload = parse_body(event)
            name = str(payload.get("name") or "").strip()
            if not name:
                return response(400, {"error": "name is required"})

            report_id = str(payload.get("reportId") or "").strip() or uuid.uuid4().hex[:20]
            now_ms = coerce_int(payload.get("createdAt"), int(time.time() * 1000))
            status = str(payload.get("status") or "pending").strip().lower()
            if status not in ALLOWED_STATUSES:
                status = "pending"

            photo_urls = payload.get("photoUrls") or []
            if isinstance(photo_urls, str):
                photo_urls = [photo_urls] if photo_urls else []

            item = {
                "reportId": report_id,
                "name": name,
                "age": coerce_int(payload.get("age"), 0),
                "gender": str(payload.get("gender") or ""),
                "missingSince": str(payload.get("missingSince") or payload.get("lastSeen") or ""),
                "lastSeenLocation": str(payload.get("lastSeenLocation") or payload.get("location") or ""),
                "contact": str(payload.get("contact") or ""),
                "emergencyContact1": str(payload.get("emergencyContact1") or ""),
                "description": str(payload.get("description") or ""),
                "photoUrls": photo_urls,
                "photoIds": payload.get("photoIds") or photo_urls,
                "photoUrl": str(payload.get("photoUrl") or (photo_urls[0] if photo_urls else "")),
                "userId": str(payload.get("userId") or ""),
                "reporterName": str(payload.get("reporterName") or ""),
                "locationLat": str(payload.get("locationLat") or ""),
                "locationLng": str(payload.get("locationLng") or ""),
                "firNumber": str(payload.get("firNumber") or ""),
                "policeStation": str(payload.get("policeStation") or ""),
                "caseSource": str(payload.get("caseSource") or "citizen_app"),
                "isPublic": bool(payload.get("isPublic", True)),
                "embedding": str(payload.get("embedding") or ""),
                "status": status,
                "createdAt": now_ms,
                "updatedAt": now_ms,
            }
            table.put_item(Item=item)

            topic_arn = os.environ.get("ALERTS_TOPIC_ARN")
            if topic_arn and status == "active":
                _get_sns().publish(
                    TopicArn=topic_arn,
                    Subject=f"HopeConnect Active Missing Case: {name}",
                    Message=f'{{"event":"CASE_ACTIVE","reportId":"{report_id}","name":"{name}"}}',
                )
            return response(201, {"reportId": report_id, "case": item})

        if method == "PATCH":
            report_id = path_params.get("id")
            if not report_id:
                return response(400, {"error": "Missing case id"})
            payload = parse_body(event)

            if "status" in payload:
                new_status = str(payload.get("status") or "").strip().lower()
                if new_status not in ALLOWED_STATUSES:
                    return response(400, {"error": "Invalid status"})
                payload["status"] = new_status

            updates = {k: v for k, v in payload.items() if k in ALLOWED_UPDATE_FIELDS}
            if not updates:
                return response(400, {"error": "No valid update fields supplied"})

            updates["updatedAt"] = int(time.time() * 1000)
            expr_parts = []
            expr_names = {}
            expr_values = {}
            for idx, (field, value) in enumerate(updates.items()):
                nk = f"#f{idx}"
                vk = f":v{idx}"
                expr_names[nk] = field
                expr_values[vk] = value
                expr_parts.append(f"{nk} = {vk}")

            table.update_item(
                Key={"reportId": report_id},
                UpdateExpression="SET " + ", ".join(expr_parts),
                ExpressionAttributeNames=expr_names,
                ExpressionAttributeValues=expr_values,
            )
            return response(200, {"reportId": report_id, "updated": updates, "status": updates.get("status")})

        if method == "DELETE":
            report_id = path_params.get("id")
            if not report_id:
                return response(400, {"error": "Missing case id"})
            table.delete_item(Key={"reportId": report_id})
            return response(200, {"deleted": True, "reportId": report_id})

        return response(405, {"error": f"Unsupported method {method} ({route_key})"})
    except Exception as exc:
        return safe_error_response("reports_handler", exc)
