// Copy this file to police-portal/config.js and fill in your deployed backend keys.
// Keep values aligned with root local.properties.
window.HOPECONNECT_CONFIG = {
  provider: "aws",
  awsEndpoint: "https://your-api-id.execute-api.ap-south-1.amazonaws.com",
  region: "ap-south-1",
  userPoolId: "ap-south-1_xxxxxxxxx",
  userPoolClientId: "your_cognito_client_id",
  mediaBucket: "your_s3_media_bucket",
  snsTopicArn: "arn:aws:sns:ap-south-1:123456789012:hopeconnect-alerts-dev",
  endpoint: "https://cloud.appwrite.io/v1",
  projectId: "your_project_id_here",
  dbId: "your_database_id_here",
  collectionId: "reports"
};
