import os
import time
import uuid

import boto3
from boto3.dynamodb.conditions import Key

from common import coerce_int, get_method, get_path, parse_body, response, safe_error_response


def _ddb():
    return boto3.resource("dynamodb")


def _table(env_key, default_name):
    return _ddb().Table(os.environ.get(env_key, default_name))


def _handle_sightings(method, path_params, query_params, payload):
    table = _table("SIGHTINGS_TABLE", "HopeConnectSightings-dev")
    if method == "GET":
        report_id = (query_params.get("reportId") or "").strip()
        user_id = (query_params.get("userId") or "").strip()
        if report_id:
            items = table.query(
                IndexName="ReportIdIndex",
                KeyConditionExpression=Key("reportId").eq(report_id),
            ).get("Items", [])
        else:
            items = table.scan(Limit=100).get("Items", [])
        if user_id:
            items = [i for i in items if str(i.get("userId") or "") == user_id]
        items.sort(key=lambda x: coerce_int(x.get("createdAt"), 0), reverse=True)
        return response(200, {"sightings": items, "count": len(items)})

    if method == "POST":
        sighting_id = str(payload.get("sightingId") or "").strip() or uuid.uuid4().hex[:20]
        now_ms = coerce_int(payload.get("createdAt"), int(time.time() * 1000))
        item = dict(payload)
        item["sightingId"] = sighting_id
        item["createdAt"] = now_ms
        item.setdefault("status", "pending")
        table.put_item(Item=item)
        return response(201, {"sightingId": sighting_id, "sighting": item})

    if method == "PATCH":
        sighting_id = path_params.get("id")
        if not sighting_id:
            return response(400, {"error": "Missing sighting id"})
        status = str(payload.get("status") or "").strip().lower()
        expr_parts = ["updatedAt = :u"]
        expr_names = {}
        expr_values = {":u": int(time.time() * 1000)}
        if status:
            expr_names["#s"] = "status"
            expr_values[":st"] = status
            expr_parts.append("#s = :st")
        if "resolved" in payload:
            expr_values[":res"] = bool(payload["resolved"])
            expr_parts.append("resolved = :res")
        kwargs = {
            "Key": {"sightingId": sighting_id},
            "UpdateExpression": "SET " + ", ".join(expr_parts),
            "ExpressionAttributeValues": expr_values,
        }
        if expr_names:
            kwargs["ExpressionAttributeNames"] = expr_names
        table.update_item(**kwargs)
        return response(200, {"sightingId": sighting_id, "status": status or "updated"})

    return response(405, {"error": f"Unsupported method {method}"})


def _handle_notifications(method, path_params, query_params, payload):
    table = _table("NOTIFICATIONS_TABLE", "HopeConnectNotifications-dev")
    if method == "GET":
        user_id = (query_params.get("userId") or "").strip()
        notif_type = (query_params.get("type") or "").strip().lower()
        limit = max(1, min(coerce_int(query_params.get("limit"), 50), 200))
        if user_id:
            items = table.query(
                IndexName="UserCreatedAtIndex",
                KeyConditionExpression=Key("userId").eq(user_id),
                ScanIndexForward=False,
                Limit=limit,
            ).get("Items", [])
        else:
            items = table.scan(Limit=limit).get("Items", [])
            items.sort(key=lambda x: coerce_int(x.get("createdAt"), 0), reverse=True)
        if notif_type:
            items = [i for i in items if str(i.get("type") or "").lower() == notif_type]
        return response(200, {"notifications": items, "count": len(items)})

    if method == "POST":
        notif_id = str(payload.get("notificationId") or "").strip() or uuid.uuid4().hex[:20]
        now_ms = coerce_int(payload.get("createdAt"), int(time.time() * 1000))
        item = dict(payload)
        item["notificationId"] = notif_id
        item["createdAt"] = now_ms
        item.setdefault("isRead", False)
        item.setdefault("status", "unread")
        table.put_item(Item=item)
        return response(201, {"notificationId": notif_id, "notification": item})

    if method == "PATCH":
        notif_id = path_params.get("id")
        if not notif_id:
            return response(400, {"error": "Missing notification id"})
        updates = {}
        if "status" in payload:
            updates["status"] = str(payload["status"])
        if "isRead" in payload:
            updates["isRead"] = bool(payload["isRead"])
        if not updates:
            updates["isRead"] = True
        updates["updatedAt"] = int(time.time() * 1000)
        expr_parts, expr_names, expr_values = [], {}, {}
        for idx, (k, v) in enumerate(updates.items()):
            expr_names[f"#f{idx}"] = k
            expr_values[f":v{idx}"] = v
            expr_parts.append(f"#f{idx} = :v{idx}")
        table.update_item(
            Key={"notificationId": notif_id},
            UpdateExpression="SET " + ", ".join(expr_parts),
            ExpressionAttributeNames=expr_names,
            ExpressionAttributeValues=expr_values,
        )
        return response(200, {"notificationId": notif_id, "updated": updates})

    return response(405, {"error": f"Unsupported method {method}"})


def _handle_helps(method, query_params, payload):
    table = _table("HELPS_TABLE", "HopeConnectHelps-dev")
    if method == "GET":
        helper_id = (query_params.get("helperId") or "").strip()
        watcher_id = (query_params.get("watcherUserId") or "").strip()
        reporter_id = (query_params.get("reporterId") or "").strip()
        report_id = (query_params.get("reportId") or "").strip()
        items = table.scan(Limit=150).get("Items", [])
        if helper_id:
            items = [i for i in items if str(i.get("helperId") or i.get("watcherUserId") or "") == helper_id]
        if watcher_id:
            items = [i for i in items if str(i.get("watcherUserId") or i.get("helperId") or "") == watcher_id]
        if reporter_id:
            items = [i for i in items if str(i.get("reporterId") or "") == reporter_id]
        if report_id:
            items = [i for i in items if str(i.get("reportId") or "") == report_id]
        items.sort(key=lambda x: coerce_int(x.get("createdAt"), 0), reverse=True)
        return response(200, {"helps": items, "count": len(items)})

    if method == "POST":
        help_id = str(payload.get("helpId") or "").strip() or uuid.uuid4().hex[:20]
        now_ms = coerce_int(payload.get("createdAt"), int(time.time() * 1000))
        item = dict(payload)
        item["helpId"] = help_id
        item["createdAt"] = now_ms
        table.put_item(Item=item)
        return response(201, {"helpId": help_id, "help": item})

    return response(405, {"error": f"Unsupported method {method}"})


def _handle_announcements(method, path_params, payload):
    table = _table("ANNOUNCEMENTS_TABLE", "HopeConnectAnnouncements-dev")
    if method == "GET":
        items = table.scan(Limit=100).get("Items", [])
        items.sort(key=lambda x: coerce_int(x.get("createdAt"), 0), reverse=True)
        return response(200, {"announcements": items, "count": len(items)})

    if method == "POST":
        ann_id = str(payload.get("announcementId") or "").strip() or uuid.uuid4().hex[:20]
        now_ms = coerce_int(payload.get("createdAt"), int(time.time() * 1000))
        item = dict(payload)
        item["announcementId"] = ann_id
        item["createdAt"] = now_ms
        table.put_item(Item=item)
        return response(201, {"announcementId": ann_id, "announcement": item})

    if method == "DELETE":
        ann_id = path_params.get("id")
        if not ann_id:
            return response(400, {"error": "Missing announcement id"})
        table.delete_item(Key={"announcementId": ann_id})
        return response(200, {"deleted": True, "announcementId": ann_id})

    return response(405, {"error": f"Unsupported method {method}"})


def _handle_chats(method, path, path_params, query_params, payload):
    chats_table = _table("CHATS_TABLE", "HopeConnectChats-dev")
    msgs_table = _table("MESSAGES_TABLE", "HopeConnectMessages-dev")

    if "/messages" in path:
        if method == "GET":
            chat_id = path_params.get("id") or query_params.get("chatId") or ""
            if not chat_id:
                return response(400, {"error": "chatId is required"})
            items = msgs_table.query(
                IndexName="ChatCreatedAtIndex",
                KeyConditionExpression=Key("chatId").eq(chat_id),
                ScanIndexForward=True,
                Limit=200,
            ).get("Items", [])
            return response(200, {"messages": items, "count": len(items)})

        if method == "POST":
            chat_id = path_params.get("id") or str(payload.get("chatId") or "").strip()
            if not chat_id:
                return response(400, {"error": "chatId is required"})
            msg_id = str(payload.get("messageId") or "").strip() or uuid.uuid4().hex[:20]
            now_ms = coerce_int(payload.get("createdAt"), int(time.time() * 1000))
            item = dict(payload)
            item["messageId"] = msg_id
            item["chatId"] = chat_id
            item["createdAt"] = now_ms
            item.setdefault("isDeleted", False)
            msgs_table.put_item(Item=item)

            preview = str(payload.get("text") or ("Photo" if payload.get("imageUrl") else ""))[:120]
            try:
                chats_table.update_item(
                    Key={"chatId": chat_id},
                    UpdateExpression="SET lastMessage = :lm, lastMessageAt = :t",
                    ExpressionAttributeValues={":lm": preview, ":t": now_ms},
                )
            except Exception:
                pass
            return response(201, {"messageId": msg_id, "message": item})

        if method == "PATCH":
            msg_id = path_params.get("id")
            if not msg_id:
                return response(400, {"error": "Missing message id"})
            allowed = {"text", "read", "delivered", "deletedFor", "deletedAll", "type", "fileUrl", "fileName"}
            updates = {k: v for k, v in payload.items() if k in allowed}
            if not updates:
                updates = {"text": str(payload.get("text") or "")}
            updates["updatedAt"] = int(time.time() * 1000)
            expr_parts, expr_names, expr_values = [], {}, {}
            for idx, (k, v) in enumerate(updates.items()):
                expr_names[f"#f{idx}"] = k
                expr_values[f":v{idx}"] = v
                expr_parts.append(f"#f{idx} = :v{idx}")
            msgs_table.update_item(
                Key={"messageId": msg_id},
                UpdateExpression="SET " + ", ".join(expr_parts),
                ExpressionAttributeNames=expr_names,
                ExpressionAttributeValues=expr_values,
            )
            return response(200, {"messageId": msg_id, "updated": updates})

        if method == "DELETE":
            msg_id = path_params.get("id")
            if not msg_id:
                return response(400, {"error": "Missing message id"})
            msgs_table.delete_item(Key={"messageId": msg_id})
            return response(200, {"deleted": True, "messageId": msg_id})

    # /chats endpoints
    if method == "GET":
        user_id = (query_params.get("userId") or "").strip()
        items = chats_table.scan(Limit=150).get("Items", [])
        if user_id:
            items = [
                c for c in items
                if user_id in (c.get("participants") or [])
                or c.get("participant1") == user_id
                or c.get("participant2") == user_id
            ]
        items.sort(key=lambda c: coerce_int(c.get("lastMessageAt") or c.get("createdAt"), 0), reverse=True)
        return response(200, {"chats": items, "count": len(items)})

    if method == "POST":
        p1 = str(payload.get("participant1") or "").strip()
        p2 = str(payload.get("participant2") or "").strip()
        participants = payload.get("participants") or ([x for x in [p1, p2] if x])
        existing_items = chats_table.scan(Limit=150).get("Items", [])
        if len(participants) >= 2:
            pset = set(participants)
            for c in existing_items:
                cset = set(c.get("participants") or [c.get("participant1"), c.get("participant2")])
                if pset.issubset(cset) and (not payload.get("reportId") or c.get("reportId") == payload.get("reportId")):
                    return response(200, {"chatId": c["chatId"], "chat": c, "existing": True})

        chat_id = str(payload.get("chatId") or "").strip() or uuid.uuid4().hex[:20]
        now_ms = coerce_int(payload.get("createdAt"), int(time.time() * 1000))
        item = dict(payload)
        item["chatId"] = chat_id
        item["participants"] = participants
        item["createdAt"] = now_ms
        item.setdefault("lastMessageAt", now_ms)
        chats_table.put_item(Item=item)
        return response(201, {"chatId": chat_id, "chat": item})

    if method == "PATCH":
        chat_id = path_params.get("id")
        if not chat_id:
            return response(400, {"error": "Missing chat id"})
        last_time = str(payload.get("lastMessageTime") or "")
        chats_table.update_item(
            Key={"chatId": chat_id},
            UpdateExpression="SET lastMessage = :lm, lastMessageTime = :lt, lastMessageAt = :t",
            ExpressionAttributeValues={
                ":lm": str(payload.get("lastMessage") or ""),
                ":lt": last_time,
                ":t": coerce_int(payload.get("lastMessageAt"), int(time.time() * 1000)),
            },
        )
        return response(200, {"chatId": chat_id})

    return response(405, {"error": f"Unsupported method {method}"})


def lambda_handler(event, context=None):
    method = get_method(event)
    if method == "OPTIONS":
        return response(200, {"ok": True})

    path = get_path(event).lower()
    path_params = event.get("pathParameters") or {}
    query_params = event.get("queryStringParameters") or {}

    try:
        payload = parse_body(event) if method in {"POST", "PATCH", "PUT"} else {}
        if path.startswith("/sightings"):
            return _handle_sightings(method, path_params, query_params, payload)
        if path.startswith("/notifications"):
            return _handle_notifications(method, path_params, query_params, payload)
        if path.startswith("/helps"):
            return _handle_helps(method, query_params, payload)
        if path.startswith("/announcements"):
            return _handle_announcements(method, path_params, payload)
        if path.startswith("/chats") or path.startswith("/messages"):
            return _handle_chats(method, path, path_params, query_params, payload)
        return response(404, {"error": f"Unknown route {path}"})
    except Exception as exc:
        return safe_error_response("community_handler", exc)
