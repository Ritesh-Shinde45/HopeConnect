import base64
import json
import os
import time
import uuid

import boto3

from common import coerce_int, get_method, get_path, parse_body, response, safe_error_response


def _get_clients():
    return (
        boto3.client("rekognition"),
        boto3.resource("dynamodb"),
        boto3.client("sns"),
    )


def _ensure_collection(rekognition, collection_id):
    try:
        rekognition.create_collection(CollectionId=collection_id)
    except rekognition.exceptions.ResourceAlreadyExistsException:
        pass


def lambda_handler(event, context=None):
    method = get_method(event)
    if method == "OPTIONS":
        return response(200, {"ok": True})

    path = get_path(event).lower()
    path_params = event.get("pathParameters") or {}
    query_params = event.get("queryStringParameters") or {}
    collection_id = os.environ.get("REKOGNITION_COLLECTION_ID", "hopeconnect-missing-faces")
    bucket = os.environ.get("MEDIA_BUCKET", "hopeconnect-media")

    try:
        rekognition, dynamodb, sns = _get_clients()
        alerts_table = dynamodb.Table(os.environ.get("ALERTS_TABLE", "HopeConnectCctvAlerts-dev"))

        if path.startswith("/alerts") or method in {"GET", "PATCH"}:
            if method == "GET":
                limit = max(1, min(coerce_int(query_params.get("limit"), 50), 200))
                res = alerts_table.scan(Limit=limit)
                alerts = sorted(
                    res.get("Items", []),
                    key=lambda x: coerce_int(x.get("createdAt"), 0),
                    reverse=True,
                )
                return response(200, {"alerts": alerts, "count": len(alerts)})

            if method == "PATCH":
                alert_id = path_params.get("id")
                if not alert_id:
                    return response(400, {"error": "Missing alert id"})
                payload = parse_body(event)
                new_status = str(payload.get("status") or "dispatched").strip().lower()
                alerts_table.update_item(
                    Key={"alertId": alert_id},
                    UpdateExpression="SET #s = :st, updatedAt = :u",
                    ExpressionAttributeNames={"#s": "status"},
                    ExpressionAttributeValues={":st": new_status, ":u": int(time.time() * 1000)},
                )
                return response(200, {"alertId": alert_id, "status": new_status})

        payload = parse_body(event)
        _ensure_collection(rekognition, collection_id)

        if path.endswith("/index"):
            report_id = str(payload.get("reportId") or "").strip()
            s3_key = str(payload.get("s3Key") or "").strip()
            if not report_id or not s3_key:
                return response(400, {"error": "reportId and s3Key are required"})

            res = rekognition.index_faces(
                CollectionId=collection_id,
                Image={"S3Object": {"Bucket": bucket, "Name": s3_key}},
                ExternalImageId=report_id,
                MaxFaces=1,
                QualityFilter="AUTO",
            )
            face_records = res.get("FaceRecords", [])
            face_id = face_records[0]["Face"]["FaceId"] if face_records else None
            return response(200, {"reportId": report_id, "faceId": face_id})

        threshold = float(payload.get("threshold") or 80.0)
        if payload.get("s3Key"):
            image_spec = {"S3Object": {"Bucket": bucket, "Name": payload["s3Key"]}}
        elif payload.get("imageBase64"):
            image_spec = {"Bytes": base64.b64decode(payload["imageBase64"])}
        else:
            return response(400, {"error": "Provide s3Key or imageBase64"})

        res = rekognition.search_faces_by_image(
            CollectionId=collection_id,
            Image=image_spec,
            FaceMatchThreshold=threshold,
            MaxFaces=5,
        )

        reports_table = dynamodb.Table(os.environ.get("REPORTS_TABLE", "HopeConnectReports-dev"))
        matches = []
        for m in res.get("FaceMatches", []):
            ext_id = m.get("Face", {}).get("ExternalImageId", "")
            sim = round(float(m.get("Similarity") or 0.0), 2)
            case_name = ""
            try:
                if ext_id:
                    case_item = reports_table.get_item(Key={"reportId": ext_id}).get("Item")
                    if case_item:
                        case_name = str(case_item.get("name") or "")
            except Exception:
                pass
            matches.append({"reportId": ext_id, "name": case_name, "similarity": sim})

        if matches:
            alert_id = uuid.uuid4().hex[:20]
            source = str(payload.get("source") or "Mobile / Cloud AI Scan")
            alert_item = {
                "alertId": alert_id,
                "source": source,
                "matches": matches,
                "personName": matches[0].get("name") or matches[0].get("reportId"),
                "similarity": str(matches[0].get("similarity")),
                "createdAt": int(time.time() * 1000),
                "status": "pending_dispatch",
            }
            alerts_table.put_item(Item=alert_item)

            topic_arn = os.environ.get("ALERTS_TOPIC_ARN")
            if topic_arn:
                sns.publish(
                    TopicArn=topic_arn,
                    Subject=f"HopeConnect AI Match Alert ({matches[0]['similarity']}%)",
                    Message=json.dumps({
                        "alertId": alert_id,
                        "source": source,
                        "topMatch": matches[0],
                    }),
                )

        return response(200, {"matches": matches, "count": len(matches)})
    except Exception as exc:
        return safe_error_response("face_match_handler", exc)
