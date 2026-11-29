#!/usr/bin/env python3
"""
HopeConnect Hackathon CCTV Demo CLI

Demonstrates live CCTV face matching against Amazon Rekognition using ANY of:
  1. An .mp4 video clip:        python backend/cctv_scanner/demo_live_feed.py --video demo.mp4
  2. Laptop webcam:             python backend/cctv_scanner/demo_live_feed.py --webcam
  3. Smartphone IP Webcam app:  python backend/cctv_scanner/demo_live_feed.py --mobile-url http://192.168.1.50:8080/shot.jpg
"""

import argparse
import json
import os
import subprocess
import tempfile
import time
import urllib.request

from scanner import CameraFeed, scan_frame_if_authorized, post_match_to_aws


def _read_aws_endpoint(local_props_path="local.properties"):
    if not os.path.exists(local_props_path):
        return ""
    with open(local_props_path, "r", encoding="utf-8") as fh:
        for line in fh:
            if line.strip().startswith("AWS_API_ENDPOINT="):
                return line.split("=", 1)[1].strip().replace("\\:", ":")
    return ""


def _grab_frame_ffmpeg(input_args):
    fd, tmp_jpg = tempfile.mkstemp(suffix=".jpg")
    os.close(fd)
    try:
        cmd = ["ffmpeg", "-y", "-loglevel", "error", *input_args, "-vframes", "1", tmp_jpg]
        subprocess.run(cmd, check=True, timeout=15)
        with open(tmp_jpg, "rb") as fh:
            return fh.read()
    finally:
        if os.path.exists(tmp_jpg):
            os.remove(tmp_jpg)


def _grab_mobile_snapshot(url):
    req = urllib.request.Request(url, headers={"User-Agent": "HopeConnect-CCTV/1.0"})
    with urllib.request.urlopen(req, timeout=10) as resp:
        return resp.read()


def main():
    parser = argparse.ArgumentParser(description="HopeConnect Live CCTV Demo Scanner")
    parser.add_argument("--api", default="", help="AWS API Gateway URL (auto-read from local.properties if omitted)")
    parser.add_argument("--camera-id", default="DEMO-CAM-01")
    parser.add_argument("--location", default="Hackathon Live Stage")
    parser.add_argument("--authority-ref", default="POLICE-PERMIT-DEMO-2026")
    parser.add_argument("--threshold", type=float, default=75.0)
    parser.add_argument("--interval", type=float, default=3.0, help="Seconds between frame scans")
    parser.add_argument("--video", default="", help="Path to an .mp4 video file")
    parser.add_argument("--mobile-url", default="", help="HTTP snapshot URL from mobile IP Webcam app (e.g. http://192.168.1.x:8080/shot.jpg)")
    parser.add_argument("--webcam", action="store_true", help="Capture from laptop webcam via OpenCV or FFmpeg")
    parser.add_argument("--dshow-device", default="Integrated Camera", help="Windows DirectShow camera name if cv2 is absent")
    args = parser.parse_args()

    api_endpoint = (args.api or _read_aws_endpoint()).rstrip("/")
    if not api_endpoint:
        raise SystemExit("Missing AWS endpoint. Pass --api or configure AWS_API_ENDPOINT in local.properties.")

    feed = CameraFeed(
        camera_id=args.camera_id,
        location=args.location,
        authority_ref=args.authority_ref,
        feed_type="public_cctv_demo",
        stream_url=args.video or args.mobile_url or "webcam:0",
        authorized=True,
    )

    cv2 = None
    cap = None
    if args.webcam or args.video:
        try:
            import cv2 as _cv2
            cv2 = _cv2
            cap = cv2.VideoCapture(0 if args.webcam else args.video)
        except ImportError:
            cv2 = None

    print(f"[CCTV] Authorised feed={feed.camera_id} | endpoint={api_endpoint}")
    print("[CCTV] Press Ctrl+C to stop.\n")

    offset_sec = 0.0
    try:
        while True:
            frame_bytes = b""
            if args.mobile_url:
                frame_bytes = _grab_mobile_snapshot(args.mobile_url)
            elif cap is not None and cv2 is not None:
                ok, frame = cap.read()
                if not ok and args.video:
                    cap.set(cv2.CAP_PROP_POS_FRAMES, 0)
                    ok, frame = cap.read()
                if ok:
                    ok_enc, buf = cv2.imencode(".jpg", frame)
                    if ok_enc:
                        frame_bytes = buf.tobytes()
            elif args.video:
                frame_bytes = _grab_frame_ffmpeg(["-ss", str(offset_sec), "-i", args.video])
                offset_sec += args.interval
            elif args.webcam:
                frame_bytes = _grab_frame_ffmpeg(["-f", "dshow", "-i", f"video={args.dshow_device}"])
            else:
                raise SystemExit("Specify one of --webcam, --video <file.mp4>, or --mobile-url <http://...>")

            if frame_bytes:
                alert = scan_frame_if_authorized(
                    feed,
                    frame_bytes,
                    lambda img, src, thr: post_match_to_aws(api_endpoint, img, src, thr),
                    threshold=args.threshold,
                )
                if alert:
                    print("[ALERT] Match detected!", json.dumps(alert, indent=2))
                else:
                    print(f"[SCAN] {time.strftime('%H:%M:%S')} — No match (frame discarded)")
            time.sleep(args.interval)
    except KeyboardInterrupt:
        print("\n[CCTV] Stopped.")
    finally:
        if cap is not None:
            cap.release()


if __name__ == "__main__":
    main()
