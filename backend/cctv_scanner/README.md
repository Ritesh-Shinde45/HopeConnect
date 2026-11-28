# HopeConnect Phase 4 — Authorised Public CCTV Scanning Pilot

Edge/ECS frame-sampling worker designed for district-level police pilots.

## Privacy & Legal Guardrails
- **Explicit Police Authorisation Required**: `scanner.py` enforces `authorized == true`, a valid `authorityRef` permit ID, and blocks private feeds.
- **Zero Bystander Retention**: Sampled frames that do not match an active missing person above threshold (`>= 80%`) are discarded immediately in memory.
- **Instant Authority & Family Alerts**: Qualified matches are dispatched to the Phase 3 `/ai/match` endpoint (Amazon Rekognition + DynamoDB + SNS).

## Run Unit Tests
```bash
python -m unittest discover -s backend/cctv_scanner/tests -v
```
