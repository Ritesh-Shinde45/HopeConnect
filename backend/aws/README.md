# HopeConnect Phase 3 — AWS Serverless Backend

AWS SAM template and Lambda handlers implementing the Phase 3 cloud migration planned in the Seva Innovation Challenge 2026 pitch deck:
- **Auth**: Amazon Cognito (`UserPool`, `UserPoolClient`, `PoliceOfficers` group)
- **Database**: Amazon DynamoDB pay-per-request tables (`Reports`, `Sightings`, `CctvAlerts`)
- **Storage**: Private AES-256 Amazon S3 media bucket with presigned upload/view URLs
- **Cloud AI**: Amazon Rekognition Face Collection indexing & matching (`/ai/index`, `/ai/match`)
- **Alerts**: Amazon SNS instant notifications for active cases & high-confidence AI matches

## Deploy with AWS SAM
```bash
cd backend/aws
sam build
sam deploy --guided
```

Copy the output `ApiEndpoint` into the Android app's **Cloud Backend Config** (or `CloudConfig`) or the **Police Command Portal** (`police-portal/` → *Backend Connection* → *AWS API Gateway*).

## Run Lambda Unit Tests
```bash
python -m unittest discover -s backend/aws/tests -v
```
