// Copy to police-portal/config.js (gitignored) and fill your AWS API Gateway URL.
window.HOPECONNECT_CONFIG = {
  provider: "aws",
  awsEndpoint: "https://your-api-id.execute-api.ap-south-1.amazonaws.com",
  region: "ap-south-1",
  userPoolId: "ap-south-1_xxxxxxxxx",
  userPoolClientId: "xxxxxxxxxxxxxxxxxxxxxxxxxx"
};
