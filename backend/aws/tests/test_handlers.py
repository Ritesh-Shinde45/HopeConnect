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

import auth_handler
import community_handler
import face_match_handler
import media_handler
import reports_handler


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
        self.assertEqual(res["headers"]["Access-Control-Allow-Origin"], "*")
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

    def test_reports_get_by_id_and_delete(self):
        fake_table = MagicMock()
        fake_table.get_item.return_value = {"Item": {"reportId": "r9", "name": "Dev"}}
        with patch.object(reports_handler, "_get_table", return_value=fake_table):
            res = reports_handler.lambda_handler({
                "requestContext": {"http": {"method": "GET"}},
                "pathParameters": {"id": "r9"},
            })
            self.assertEqual(res["statusCode"], 200)
            self.assertEqual(json.loads(res["body"])["case"]["name"], "Dev")

            del_res = reports_handler.lambda_handler({
                "requestContext": {"http": {"method": "DELETE"}},
                "pathParameters": {"id": "r9"},
            })
            self.assertEqual(del_res["statusCode"], 200)
            fake_table.delete_item.assert_called_once()

    def test_media_presign_returns_urls_and_permanent_view_when_domain_present(self):
        fake_s3 = MagicMock()
        fake_s3.generate_presigned_url.side_effect = ["https://put-url", "https://get-url"]
        with patch.object(media_handler, "_get_s3", return_value=fake_s3):
            res = media_handler.lambda_handler({"body": json.dumps({"contentType": "image/jpeg"})})
        self.assertEqual(res["statusCode"], 200)
        body = json.loads(res["body"])
        self.assertEqual(body["uploadUrl"], "https://put-url")
        self.assertEqual(body["viewUrl"], "https://get-url")

        fake_s32 = MagicMock()
        fake_s32.generate_presigned_url.side_effect = ["https://put2", "https://get2"]
        with patch.object(media_handler, "_get_s3", return_value=fake_s32):
            res2 = media_handler.lambda_handler({
                "requestContext": {"domainName": "abc.execute-api.ap-south-1.amazonaws.com", "http": {"method": "POST"}},
                "body": json.dumps({"contentType": "image/jpeg", "folder": "reports"}),
            })
        body2 = json.loads(res2["body"])
        self.assertTrue(body2["viewUrl"].startswith("https://abc.execute-api.ap-south-1.amazonaws.com/media/view?key=reports/"))

    def test_face_match_records_alert_and_lists_alerts(self):
        fake_rek = MagicMock()
        fake_rek.exceptions.ResourceAlreadyExistsException = type("Exists", (Exception,), {})
        fake_ddb = MagicMock()
        fake_alerts_table = MagicMock()
        fake_reports_table = MagicMock()
        fake_reports_table.get_item.return_value = {"Item": {"reportId": "r1", "name": "Aarav"}}
        fake_ddb.Table.side_effect = lambda name: fake_reports_table if "Reports" in name else fake_alerts_table
        fake_sns = MagicMock()

        fake_rek.search_faces_by_image.return_value = {
            "FaceMatches": [{"Face": {"ExternalImageId": "r1"}, "Similarity": 91.45}]
        }

        with patch.object(face_match_handler, "_get_clients", return_value=(fake_rek, fake_ddb, fake_sns)), \
             patch.dict(os.environ, {"ALERTS_TOPIC_ARN": "arn:aws:sns:ap-south-1:123:alerts"}):
            res = face_match_handler.lambda_handler({
                "rawPath": "/ai/match",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"s3Key": "reports/test.jpg", "source": "CCTV #4"}),
            })
        self.assertEqual(res["statusCode"], 200)
        body = json.loads(res["body"])
        self.assertEqual(body["count"], 1)
        self.assertEqual(body["matches"][0]["reportId"], "r1")
        fake_alerts_table.put_item.assert_called_once()
        fake_sns.publish.assert_called_once()

        fake_alerts_table.scan.return_value = {"Items": [{"alertId": "a1", "createdAt": 100}]}
        with patch.object(face_match_handler, "_get_clients", return_value=(fake_rek, fake_ddb, fake_sns)):
            list_res = face_match_handler.lambda_handler({
                "rawPath": "/alerts",
                "requestContext": {"http": {"method": "GET"}},
            })
        self.assertEqual(list_res["statusCode"], 200)
        self.assertEqual(json.loads(list_res["body"])["count"], 1)

    def test_auth_register_and_login_with_hashed_password(self):
        fake_users = MagicMock()
        fake_users.query.return_value = {"Items": []}
        with patch.object(auth_handler, "_get_table", return_value=fake_users):
            reg = auth_handler.lambda_handler({
                "rawPath": "/auth/register",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({
                    "name": "Ritesh",
                    "email": "ritesh@example.com",
                    "phone": "9999999999",
                    "password": "secret123",
                }),
            })
        self.assertEqual(reg["statusCode"], 201)
        stored_item = fake_users.put_item.call_args.kwargs["Item"]
        self.assertNotIn("passwordHash", json.loads(reg["body"])["user"])
        self.assertTrue(stored_item["passwordHash"].startswith("pbkdf2_sha256$"))

        fake_users.query.return_value = {"Items": [stored_item]}
        with patch.object(auth_handler, "_get_table", return_value=fake_users):
            login_ok = auth_handler.lambda_handler({
                "rawPath": "/auth/login",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"email": "ritesh@example.com", "password": "secret123"}),
            })
            login_bad = auth_handler.lambda_handler({
                "rawPath": "/auth/login",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"email": "ritesh@example.com", "password": "wrong"}),
            })
        self.assertEqual(login_ok["statusCode"], 200)
        self.assertEqual(login_bad["statusCode"], 401)

    def test_auth_migrated_appwrite_sha256_password_login(self):
        import hashlib
        fake_users = MagicMock()
        fake_users.query.return_value = {"Items": []}
        legacy_hash = "c2FsdDEyMw==$" + hashlib.sha256(b"c2FsdDEyMw==MyOldPass1!").hexdigest()
        with patch.object(auth_handler, "_get_table", return_value=fake_users):
            reg = auth_handler.lambda_handler({
                "rawPath": "/auth/register",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({
                    "userId": "legacy1",
                    "name": "Legacy",
                    "email": "legacy@example.com",
                    "password": legacy_hash,
                    "migrated": True,
                }),
            })
        self.assertEqual(reg["statusCode"], 201)
        stored = fake_users.put_item.call_args.kwargs["Item"]
        self.assertEqual(stored["passwordHash"], legacy_hash)
        fake_users.query.return_value = {"Items": [stored]}
        with patch.object(auth_handler, "_get_table", return_value=fake_users):
            login_ok = auth_handler.lambda_handler({
                "rawPath": "/auth/login",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"email": "legacy@example.com", "password": "MyOldPass1!"}),
            })
        self.assertEqual(login_ok["statusCode"], 200)

    def test_auth_send_and_verify_email_otp(self):
        fake_users = MagicMock()
        fake_cognito = MagicMock()
        fake_users.query.return_value = {"Items": [{"userId": "u1", "email": "otp@example.com"}]}
        with patch.object(auth_handler, "_get_table", return_value=fake_users), \
             patch.object(auth_handler, "_get_cognito", return_value=fake_cognito), \
             patch.dict(os.environ, {"COGNITO_CLIENT_ID": "cid", "COGNITO_USER_POOL_ID": "pid"}):
            send_res = auth_handler.lambda_handler({
                "rawPath": "/auth/send-otp",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"email": "otp@example.com", "name": "Test User"}),
            })
            self.assertEqual(send_res["statusCode"], 200)
            fake_cognito.sign_up.assert_called_once()

            ver_res = auth_handler.lambda_handler({
                "rawPath": "/auth/verify-otp",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"email": "otp@example.com", "code": "123456"}),
            })
            self.assertEqual(ver_res["statusCode"], 200)
            fake_cognito.confirm_sign_up.assert_called_once()
            fake_users.update_item.assert_called_once()

    def test_community_notifications_and_messages(self):
        fake_table = MagicMock()
        with patch.object(community_handler, "_table", return_value=fake_table):
            res = community_handler.lambda_handler({
                "rawPath": "/notifications",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"userId": "u1", "title": "Sighting", "message": "Seen nearby"}),
            })
            self.assertEqual(res["statusCode"], 201)
            msg_res = community_handler.lambda_handler({
                "rawPath": "/chats/c1/messages",
                "requestContext": {"http": {"method": "POST"}},
                "pathParameters": {"id": "c1"},
                "body": json.dumps({"senderId": "u1", "text": "Hello"}),
            })
            self.assertEqual(msg_res["statusCode"], 201)

    def test_media_rejects_path_traversal_and_disallowed_folder(self):
        fake_s3 = MagicMock()
        with patch.object(media_handler, "_get_s3", return_value=fake_s3):
            bad_get = media_handler.lambda_handler({
                "requestContext": {"http": {"method": "GET"}},
                "queryStringParameters": {"key": "../../etc/passwd"},
            })
            bad_folder = media_handler.lambda_handler({
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({"contentType": "image/jpeg", "folder": "secrets"}),
            })
            bad_del = media_handler.lambda_handler({
                "requestContext": {"http": {"method": "DELETE"}},
                "queryStringParameters": {"key": "other_bucket_path/item.jpg"},
            })
        self.assertEqual(bad_get["statusCode"], 400)
        self.assertEqual(bad_folder["statusCode"], 400)
        self.assertEqual(bad_del["statusCode"], 400)
        fake_s3.delete_object.assert_not_called()

    def test_auth_register_blocks_privilege_escalation(self):
        fake_users = MagicMock()
        fake_users.query.return_value = {"Items": []}
        with patch.object(auth_handler, "_get_table", return_value=fake_users):
            res = auth_handler.lambda_handler({
                "rawPath": "/auth/register",
                "requestContext": {"http": {"method": "POST"}},
                "body": json.dumps({
                    "name": "Attacker",
                    "email": "attacker@example.com",
                    "password": "StrongPassword1!",
                    "role": "admin",
                }),
            })
        self.assertEqual(res["statusCode"], 201)
        stored_item = fake_users.put_item.call_args.kwargs["Item"]
        self.assertEqual(stored_item["role"], "user")


if __name__ == "__main__":
    unittest.main()
