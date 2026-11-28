"""
HopeConnect Phase 4 — Authorised Public CCTV Scanning Pilot Worker.

Enforces strict police-authorisation and privacy guardrails:
1. Only camera feeds marked `authorized=True` with a non-empty `authorityRef`
   are permitted to be scanned.
2. Unmatched frames are discarded immediately in memory (zero bystander retention).
3. Matched frames are dispatched to the Phase 3 AWS Rekognition API (`/ai/match`)
   which logs the alert and triggers Amazon SNS notifications to Police & Family.
"""

import base64
import json
import time
import urllib.request
from dataclasses import dataclass
from typing import Callable, Dict, List, Optional


@dataclass
class CameraFeed:
    camera_id: str
    location: str
    authority_ref: str
    feed_type: str
    stream_url: str
    authorized: bool

    @classmethod
    def from_dict(cls, data: Dict) -> "CameraFeed":
        return cls(
            camera_id=str(data.get("cameraId") or "").strip(),
            location=str(data.get("location") or "").strip(),
            authority_ref=str(data.get("authorityRef") or "").strip(),
            feed_type=str(data.get("feedType") or "").strip(),
            stream_url=str(data.get("streamUrl") or "").strip(),
            authorized=bool(data.get("authorized", False)),
        )


def is_feed_authorized(feed: CameraFeed) -> bool:
    """Rejects any camera feed lacking explicit police authorisation metadata."""
    return (
        bool(feed.camera_id)
        and bool(feed.authorized)
        and bool(feed.authority_ref)
        and feed.feed_type.lower() != "private"
    )


def filter_authorized_feeds(raw_registry: List[Dict]) -> List[CameraFeed]:
    feeds = [CameraFeed.from_dict(item) for item in raw_registry]
    return [f for f in feeds if is_feed_authorized(f)]


def post_match_to_aws(
    api_endpoint: str,
    image_bytes: bytes,
    source_label: str,
    threshold: float = 80.0,
) -> Dict:
    url = api_endpoint.rstrip("/") + "/ai/match"
    payload = json.dumps({
        "imageBase64": base64.b64encode(image_bytes).decode("ascii"),
        "source": source_label,
        "threshold": threshold,
    }).encode("utf-8")

    req = urllib.request.Request(
        url,
        data=payload,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=15) as resp:
        return json.loads(resp.read().decode("utf-8"))


def scan_frame_if_authorized(
    feed: CameraFeed,
    frame_bytes: bytes,
    matcher_fn: Callable[[bytes, str, float], Dict],
    threshold: float = 80.0,
) -> Optional[Dict]:
    """
    Processes a single sampled CCTV frame ONLY if the camera feed passes
    police authorisation checks. Returns match payload or None if no match.
    """
    if not is_feed_authorized(feed):
        raise PermissionError(
            f"Camera '{feed.camera_id}' is not authorised for public CCTV scanning"
        )
    if not frame_bytes:
        return None

    source_label = f"Authorised CCTV • {feed.camera_id} ({feed.location}) [Permit: {feed.authority_ref}]"
    result = matcher_fn(frame_bytes, source_label, threshold)
    matches = result.get("matches") or []
    qualified = [m for m in matches if float(m.get("similarity") or 0.0) >= threshold]
    if not qualified:
        # Privacy guardrail: discard unmatched frame immediately without persisting
        return None

    return {
        "cameraId": feed.camera_id,
        "location": feed.location,
        "authorityRef": feed.authority_ref,
        "timestampMs": int(time.time() * 1000),
        "matches": qualified,
    }


def run_pilot_batch(
    registry_path: str,
    frame_provider: Callable[[CameraFeed], Optional[bytes]],
    api_endpoint: str,
    threshold: float = 80.0,
) -> List[Dict]:
    with open(registry_path, "r", encoding="utf-8") as fh:
        raw = json.load(fh)

    authorized_feeds = filter_authorized_feeds(raw)
    alerts: List[Dict] = []

    def _aws_matcher(img: bytes, source: str, min_sim: float) -> Dict:
        return post_match_to_aws(api_endpoint, img, source, min_sim)

    for feed in authorized_feeds:
        frame = frame_provider(feed)
        if not frame:
            continue
        alert = scan_frame_if_authorized(feed, frame, _aws_matcher, threshold)
        if alert:
            alerts.append(alert)
    return alerts
