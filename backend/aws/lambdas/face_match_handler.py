import base64
import json
import os
import time
import uuid

import boto3


def _get_clients():
    return (
        boto3.client("rekognition"),
        boto3.resource("dynamodb"),
        boto3.client("sns"),
    )


def _response(status_code, body):
    return {
        "statusCode": status_code,
        "headers": {
            "Content-Type": "application/json",
            "Access-Control-Allow-Origin": "*",
        },
        "body": json.dumps(body),
    }


def _ensure_collection(rekognition, collection_id):
    try:
        rekognition.create_collection(CollectionId=collection_id)
    except rekognition.exceptions.ResourceAlreadyExistsException:
        pass


def lambda_handler(event, context=None):
    path = (event.get("rawPath") or event.get("path") or "").lower()
    collection_id = os.environ.get("REKOGNITION_COLLECTION_ID", "hopeconnect-missing-faces")
    bucket = os.environ.get("MEDIA_BUCKET", "hopeconnect-media")

    try:
        rekognition, dynamodb, sns = _get_clients()
        payload = json.loads(event.get("body") or "{}")
        _ensure_collection(rekognition, collection_id)

        if path.endswith("/index"):
            report_id = str(payload.get("reportId") or "").strip()
            s3_key = str(payload.get("s3Key") or "").strip()
            if not report_id or not s3_key:
                return _response(400, {"error": "reportId and s3Key are required"})

            res = rekognition.index_faces(
                CollectionId=collection_id,
                Image={"S3Object": {"Bucket": bucket, "Name": s3_key}},
                ExternalImageId=report_id,
                MaxFaces=1,
                QualityFilter="AUTO",
            )
            face_records = res.get("FaceRecords", [])
            face_id = face_records[0]["Face"]["FaceId"] if face_records else None
            return _response(200, {"reportId": report_id, "faceId": face_id})

        # Default: /ai/match
        threshold = float(payload.get("threshold") or 80.0)
        image_spec = {}
        if payload.get("s3Key"):
            image_spec = {"S3Object": {"Bucket": bucket, "Name": payload["s3Key"]}}
        elif payload.get("imageBase64"):
            image_spec = {"Bytes": base64.b64decode(payload["imageBase64"])}
        else:
            return _response(400, {"error": "Provide s3Key or imageBase64"})

        res = rekognition.search_faces_by_image(
            CollectionId=collection_id,
            Image=image_spec,
            FaceMatchThreshold=threshold,
            MaxFaces=5,
        )

        matches = []
        for m in res.get("FaceMatches", []):
            ext_id = m.get("Face", {}).get("ExternalImageId", "")
            sim = round(float(m.get("Similarity") or 0.0), 2)
            matches.append({"reportId": ext_id, "similarity": sim})

        if matches:
            alerts_table = dynamodb.Table(os.environ.get("ALERTS_TABLE", "HopeConnectCctvAlerts-dev"))
            alert_id = uuid.uuid4().hex[:20]
            source = str(payload.get("source") or "Mobile / Cloud AI Scan")
            alerts_table.put_item(Item={
                "alertId": alert_id,
                "source": source,
                "matches": matches,
                "createdAt": int(time.time() * 1000),
                "status": "pending_dispatch",
            })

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

        return _response(200, {"matches": matches, "count": len(matches)})
    except Exception as exc:
        return _response(500, {"error": str(exc)})
