import json
import os
import time
import uuid
from decimal import Decimal

import boto3
from boto3.dynamodb.conditions import Key


def _get_table():
    dynamodb = boto3.resource("dynamodb")
    return dynamodb.Table(os.environ.get("REPORTS_TABLE", "HopeConnectReports-dev"))


def _get_sns():
    return boto3.client("sns")


def _json_default(obj):
    if isinstance(obj, Decimal):
        return int(obj) if obj % 1 == 0 else float(obj)
    raise TypeError(f"Object of type {type(obj)} is not JSON serializable")


def _response(status_code, body):
    return {
        "statusCode": status_code,
        "headers": {
            "Content-Type": "application/json",
            "Access-Control-Allow-Origin": "*",
        },
        "body": json.dumps(body, default=_json_default),
    }


def lambda_handler(event, context=None):
    route_key = event.get("routeKey") or ""
    method = (
        event.get("requestContext", {}).get("http", {}).get("method")
        or event.get("httpMethod")
        or ""
    ).upper()
    path_params = event.get("pathParameters") or {}
    query_params = event.get("queryStringParameters") or {}

    try:
        table = _get_table()

        if method == "GET":
            status = (query_params.get("status") or "all").strip().lower()
            limit = max(1, min(int(query_params.get("limit") or 50), 200))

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
                    key=lambda x: int(x.get("createdAt") or 0),
                    reverse=True,
                )
            return _response(200, {"cases": items, "count": len(items)})

        if method == "POST":
            payload = json.loads(event.get("body") or "{}")
            name = str(payload.get("name") or "").strip()
            if not name:
                return _response(400, {"error": "name is required"})

            report_id = payload.get("reportId") or uuid.uuid4().hex[:20]
            now_ms = int(time.time() * 1000)
            status = str(payload.get("status") or "pending").lower()

            item = {
                "reportId": report_id,
                "name": name,
                "age": int(payload.get("age") or 0),
                "gender": str(payload.get("gender") or ""),
                "missingSince": str(payload.get("missingSince") or ""),
                "contact": str(payload.get("contact") or ""),
                "emergencyContact1": str(payload.get("emergencyContact1") or ""),
                "description": str(payload.get("description") or ""),
                "photoUrls": payload.get("photoUrls") or [],
                "userId": str(payload.get("userId") or ""),
                "reporterName": str(payload.get("reporterName") or ""),
                "locationLat": str(payload.get("locationLat") or ""),
                "locationLng": str(payload.get("locationLng") or ""),
                "status": status,
                "createdAt": now_ms,
            }
            table.put_item(Item=item)

            topic_arn = os.environ.get("ALERTS_TOPIC_ARN")
            if topic_arn and status == "active":
                _get_sns().publish(
                    TopicArn=topic_arn,
                    Subject=f"HopeConnect Active Missing Case: {name}",
                    Message=json.dumps({"event": "CASE_ACTIVE", "reportId": report_id, "name": name}),
                )
            return _response(201, {"reportId": report_id, "case": item})

        if method == "PATCH":
            report_id = path_params.get("id")
            if not report_id:
                return _response(400, {"error": "Missing case id"})
            payload = json.loads(event.get("body") or "{}")
            new_status = str(payload.get("status") or "").strip().lower()
            if new_status not in {"pending", "active", "found", "resolved", "fake", "rejected"}:
                return _response(400, {"error": "Invalid status"})

            table.update_item(
                Key={"reportId": report_id},
                UpdateExpression="SET #s = :st",
                ExpressionAttributeNames={"#s": "status"},
                ExpressionAttributeValues={":st": new_status},
            )
            return _response(200, {"reportId": report_id, "status": new_status})

        return _response(405, {"error": f"Unsupported method {method} ({route_key})"})
    except Exception as exc:
        return _response(500, {"error": str(exc)})
