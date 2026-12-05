#!/usr/bin/env bash
set -euo pipefail

REGION="us-east-1"
INPUT_BUCKET="ledgerpulse-statements-in"
OUTPUT_BUCKET="ledgerpulse-reports-out"
MAIN_QUEUE="ledgerpulse-reconciliation"
DLQ_NAME="ledgerpulse-reconciliation-dlq"

awslocal s3 mb "s3://${INPUT_BUCKET}" --region "${REGION}"
awslocal s3 mb "s3://${OUTPUT_BUCKET}" --region "${REGION}"

awslocal s3api put-bucket-cors --bucket "${INPUT_BUCKET}" --cors-configuration '{
  "CORSRules": [
    {
      "AllowedHeaders": ["*"],
      "AllowedMethods": ["PUT", "GET", "HEAD"],
      "AllowedOrigins": ["*"],
      "ExposeHeaders": ["ETag"]
    }
  ]
}'

DLQ_URL=$(awslocal sqs create-queue --queue-name "${DLQ_NAME}" --region "${REGION}" --query QueueUrl --output text)
DLQ_ARN=$(awslocal sqs get-queue-attributes --queue-url "${DLQ_URL}" --attribute-names QueueArn --query Attributes.QueueArn --output text)

MAIN_URL=$(awslocal sqs create-queue \
  --queue-name "${MAIN_QUEUE}" \
  --region "${REGION}" \
  --attributes "{\"VisibilityTimeout\":\"60\",\"RedrivePolicy\":\"{\\\"deadLetterTargetArn\\\":\\\"${DLQ_ARN}\\\",\\\"maxReceiveCount\\\":\\\"3\\\"}\"}" \
  --query QueueUrl --output text)
MAIN_ARN=$(awslocal sqs get-queue-attributes --queue-url "${MAIN_URL}" --attribute-names QueueArn --query Attributes.QueueArn --output text)

awslocal s3api put-bucket-notification-configuration \
  --bucket "${INPUT_BUCKET}" \
  --notification-configuration "{
    \"QueueConfigurations\": [
      {
        \"Id\": \"ledgerpulse-statement-uploaded\",
        \"QueueArn\": \"${MAIN_ARN}\",
        \"Events\": [\"s3:ObjectCreated:*\"]
      }
    ]
  }"

echo "LocalStack initialized: buckets (${INPUT_BUCKET}, ${OUTPUT_BUCKET}) and S3 -> SQS (${MAIN_QUEUE} -> ${DLQ_NAME})"
