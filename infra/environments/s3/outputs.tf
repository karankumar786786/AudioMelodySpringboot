output "s3_region" {
  description = "AWS_REGION for coreEngine and audioProcessing"
  value       = var.aws_region
}

output "temp_bucket" {
  description = "S3_TEMP_BUCKET / TEMP_BUCKET_NAME"
  value       = aws_s3_bucket.temp.id
}

output "production_bucket" {
  description = "S3_PRODUCTION_BUCKET / PRODUCTION_BUCKET_NAME"
  value       = aws_s3_bucket.production.id
}

output "lake_bucket" {
  description = "S3_LAKE_BUCKET"
  value       = aws_s3_bucket.lake.id
}

output "public_base_url" {
  description = "NEXT_PUBLIC_S3_BASE_URL / EXPO_PUBLIC_S3_BASE_URL"
  value       = "https://${aws_s3_bucket.production.bucket_regional_domain_name}"
}
