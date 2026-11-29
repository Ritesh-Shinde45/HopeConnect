import os
import sys
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
import migrate_appwrite_to_aws as mig


class MigrationTest(unittest.TestCase):
    def test_extract_bucket_and_file_from_url_and_id(self):
        url = "https://cloud.appwrite.io/v1/storage/buckets/b123/files/f999/view?project=p1"
        self.assertEqual(mig.extract_bucket_and_file(url, "def"), ("b123", "f999"))
        self.assertEqual(mig.extract_bucket_and_file("abc12345678", "def"), ("def", "abc12345678"))
        self.assertIsNone(mig.extract_bucket_and_file("https://example.com/photo.jpg", "def"))

    def test_map_report_rewrites_media_urls_in_dry_run(self):
        mm = mig.MediaMigrator(
            "https://cloud.appwrite.io/v1", "proj", "", "https://api.example.com", dry_run=True
        )
        doc = {
            "$id": "rep42",
            "$createdAt": "2026-11-28T10:00:00Z",
            "name": "Aarav",
            "age": 8,
            "status": "active",
            "photoUrl": "https://cloud.appwrite.io/v1/storage/buckets/b1/files/img1/view",
        }
        mapped = mig.map_document("reports", doc, mm, "b1", "u1", "c1")
        self.assertEqual(mapped["reportId"], "rep42")
        self.assertTrue(mapped["photoUrl"].startswith("https://api.example.com/media/view?key=reports/"))
        self.assertEqual(mapped["_s3Keys"], ["reports/b1_img1.jpg"])

    def test_map_user_preserves_role_and_migrated_flag(self):
        mm = mig.MediaMigrator(
            "https://cloud.appwrite.io/v1", "proj", "", "https://api.example.com", dry_run=True
        )
        doc = {"$id": "adm1", "name": "Inspector", "email": "POL@EXAMPLE.COM"}
        mapped = mig.map_document("admins", doc, mm, "b1", "u1", "c1")
        self.assertEqual(mapped["role"], "admin")
        self.assertEqual(mapped["email"], "pol@example.com")
        self.assertTrue(mapped["migrated"])


if __name__ == "__main__":
    unittest.main()
