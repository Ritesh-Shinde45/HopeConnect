import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

import scanner


class CctvScannerTest(unittest.TestCase):
    def test_authorisation_gate_blocks_private_or_unpermitted_feeds(self):
        feeds = [
            {
                "cameraId": "CAM-OK",
                "location": "Station Gate",
                "authorityRef": "PERMIT-001",
                "feedType": "public_rtsp",
                "streamUrl": "rtsp://ok",
                "authorized": True,
            },
            {
                "cameraId": "CAM-NO-PERMIT",
                "location": "Market",
                "authorityRef": "",
                "feedType": "public_rtsp",
                "streamUrl": "rtsp://nopermit",
                "authorized": True,
            },
            {
                "cameraId": "CAM-PRIVATE",
                "location": "Private",
                "authorityRef": "PERMIT-999",
                "feedType": "private",
                "streamUrl": "rtsp://priv",
                "authorized": True,
            },
        ]
        allowed = scanner.filter_authorized_feeds(feeds)
        self.assertEqual(len(allowed), 1)
        self.assertEqual(allowed[0].camera_id, "CAM-OK")

    def test_scan_frame_raises_for_unauthorised_feed(self):
        bad_feed = scanner.CameraFeed(
            camera_id="UNAUTH",
            location="Unknown",
            authority_ref="",
            feed_type="public_rtsp",
            stream_url="rtsp://x",
            authorized=False,
        )
        with self.assertRaises(PermissionError):
            scanner.scan_frame_if_authorized(bad_feed, b"img", lambda b, s, t: {"matches": []})

    def test_scan_frame_discards_low_confidence_and_returns_high_confidence(self):
        feed = scanner.CameraFeed(
            camera_id="CAM-1",
            location="Bus Stand",
            authority_ref="PERMIT-2026",
            feed_type="public_rtsp",
            stream_url="rtsp://bus",
            authorized=True,
        )
        no_match = scanner.scan_frame_if_authorized(
            feed, b"frame", lambda b, s, t: {"matches": [{"reportId": "r1", "similarity": 62.0}]},
            threshold=80.0,
        )
        self.assertIsNone(no_match)

        hit = scanner.scan_frame_if_authorized(
            feed, b"frame", lambda b, s, t: {"matches": [{"reportId": "r1", "similarity": 89.5}]},
            threshold=80.0,
        )
        self.assertIsNotNone(hit)
        self.assertEqual(hit["cameraId"], "CAM-1")
        self.assertEqual(hit["matches"][0]["reportId"], "r1")

    def test_run_pilot_batch_reads_registry_and_filters_authorized(self):
        registry = [
            {
                "cameraId": "CAM-A",
                "location": "Gate 1",
                "authorityRef": "PERMIT-A",
                "feedType": "public_rtsp",
                "streamUrl": "rtsp://a",
                "authorized": True,
            },
            {
                "cameraId": "CAM-B",
                "location": "Unapproved",
                "authorityRef": "",
                "feedType": "public_rtsp",
                "streamUrl": "rtsp://b",
                "authorized": False,
            },
        ]
        with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False) as tmp:
            json.dump(registry, tmp)
            reg_path = tmp.name

        try:
            seen_ids = []
            original_post = scanner.post_match_to_aws
            scanner.post_match_to_aws = lambda ep, img, src, th=80.0: {
                "matches": [{"reportId": "rep-1", "similarity": 91.0}]
            }
            try:
                def provider(f):
                    seen_ids.append(f.camera_id)
                    return b"fake-jpeg"

                alerts = scanner.run_pilot_batch(reg_path, provider, "https://api.example.com")
                self.assertEqual(seen_ids, ["CAM-A"])
                self.assertEqual(len(alerts), 1)
            finally:
                scanner.post_match_to_aws = original_post
        finally:
            os.remove(reg_path)


if __name__ == "__main__":
    unittest.main()
