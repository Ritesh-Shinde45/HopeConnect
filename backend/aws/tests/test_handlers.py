import json
import os
import sys
import types
import unittest
from unittest.mock import MagicMock, patch

# Stub boto3 when running unit tests outside an AWS Lambda environment
if "boto3" not in sys.modules:
    boto3_stub = types.ModuleType("boto3")
    boto3_stub.client = MagicMock()
    boto3_stub.resource = MagicMock()
    dynamodb_mod = types.ModuleType("boto3.dynamodb")
    conditions_mod = types.ModuleType("boto3.dynamodb.conditions")
    conditions_mod.Key = MagicMock()
    sys.modules["boto3"] = boto3_stub
    sys.modules["boto3.dynamodb"] = dynamodb_mod
    sys.modules["boto3.dynamodb.conditions"] = conditions_mod

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "lambdas")))

import reports_handler
import media_handler
import face_match_handler


class AwsHandlersTest(unittest.TestCase):
    def test_reports_get_active_queries_gsi(self):
        fake_table = MagicMock()
        fake_table.query.return_value = {
            "Items": [{"reportId": "r1", "name": "Aarav", "status": "active", "createdAt": 1000}]
        }
        with patch.object(reports_handler, "_get_table", return_value=fake_table):
            res = reports_handler.lambda_handler({
                "requestContext": {"http": {"method": "GET"}},
                "queryStringParameters": {"status": "active", "limit": "10"},
            })
        self.assertEqual(res["statusCode"], 200)
        body = json.loads(res["body"])
        self.assertEqual(body["count"], 1)
        self.assertEqual(body["cases"][0]["reportId"], "r1")

    def test_reports_post_publishes_sns_for_active_case(self):
        fake_table = MagicMock()
        fake_sns = MagicMock()
        with patch.object(reports_handler, "_get_table", return_value=fake_table), \
             patch.object(reports_handler, "_get_sns", return_value=fake_sns), \
             patch.dict(os.environ, {"ALERTS_TOPIC_ARN": "arn:aws:sns:ap-south-1:123:alerts"}):
            res = reports_handler.lambda_handler({
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"name": "Meera", "age": 65, "status": "active"}),
            })
        self.assertEqual(res["statusCode"], 201)
        fake_table.put_item.assert_called_once()
        fake_sns.publish.assert_called_once()

    def test_reports_patch_rejects_invalid_status(self):
        fake_table = MagicMock()
        with patch.object(reports_handler, "_get_table", return_value=fake_table):
            res = reports_handler.lambda_handler({
                "requestContext": {"http": {"method": "PATCH"}},
                "pathParameters": {"id": "r1"},
                "body": json.dumps({"status": "invalid_state"}),
            })
        self.assertEqual(res["statusCode"], 400)

    def test_media_presign_returns_urls(self):
        fake_s3 = MagicMock()
        fake_s3.generate_presigned_url.side_effect = ["https://put-url", "https://get-url"]
        with patch.object(media_handler, "_get_s3", return_value=fake_s3):
            res = media_handler.lambda_handler({"body": json.dumps({"contentType": "image/jpeg"})})
        self.assertEqual(res["statusCode"], 200)
        body = json.loads(res["body"])
        self.assertEqual(body["uploadUrl"], "https://put-url")
        self.assertEqual(body["viewUrl"], "https://get-url")

    def test_face_match_records_alert_and_publishes_sns(self):
        fake_rek = MagicMock()
        fake_rek.exceptions.ResourceAlreadyExistsException = type("Exists", (Exception,), {})
        fake_ddb = MagicMock()
        fake_alerts_table = MagicMock()
        fake_ddb.Table.return_value = fake_alerts_table
        fake_sns = MagicMock()

        fake_rek.search_faces_by_image.return_value = {
            "FaceMatches": [{"Face": {"ExternalImageId": "r1"}, "Similarity": 91.45}]
        }

        with patch.object(face_match_handler, "_get_clients", return_value=(fake_rek, fake_ddb, fake_sns)), \
             patch.dict(os.environ, {"ALERTS_TOPIC_ARN": "arn:aws:sns:ap-south-1:123:alerts"}):
            res = face_match_handler.lambda_handler({
                "rawPath": "/ai/match",
                "body": json.dumps({"s3Key": "reports/test.jpg", "source": "CCTV #4"}),
            })
        self.assertEqual(res["statusCode"], 200)
        body = json.loads(res["body"])
        self.assertEqual(body["count"], 1)
        self.assertEqual(body["matches"][0]["reportId"], "r1")
        fake_alerts_table.put_item.assert_called_once()
        fake_sns.publish.assert_called_once()


if __name__ == "__main__":
    unittest.main()
