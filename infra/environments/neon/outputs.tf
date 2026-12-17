output "project_id" {
  value = neon_project.this.id
}

output "s3_endpoint" {
  description = "AWS_ENDPOINT_URL_S3 for every service"
  value       = neon_bucket.production.s3_endpoint
}

output "s3_region" {
  description = "AWS_REGION for every service"
  value       = neon_bucket.production.region
}

output "temp_bucket" {
  value = neon_bucket.temp.name
}

output "production_bucket" {
  value = neon_bucket.production.name
}

output "lake_bucket" {
  value = neon_bucket.lake.name
}

output "public_base_url" {
  description = "NEXT_PUBLIC_S3_BASE_URL: production bucket ka public URL"
  value       = "${neon_bucket.production.s3_endpoint}/${neon_bucket.production.name}"
}

output "access_key_id" {
  description = "AWS_ACCESS_KEY_ID"
  value       = neon_service_credential.services.token_id
}

output "secret_access_key" {
  description = "AWS_SECRET_ACCESS_KEY"
  value       = neon_service_credential.services.s3_secret_access_key
  sensitive   = true
}
