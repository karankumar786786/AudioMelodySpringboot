variable "project_name" {
  type        = string
  description = "Project tag applied to all buckets"
  default     = "one-melody"
}

variable "aws_region" {
  type        = string
  description = "AWS region for the S3 buckets"
  default     = "ap-south-1"
}

variable "temp_bucket_name" {
  type        = string
  description = "Private bucket for raw uploads before processing"
  default     = "one-melody-one-org-temp"
}

variable "production_bucket_name" {
  type        = string
  description = "Public-read bucket serving processed audio, video, HLS/DASH, and shorts"
  default     = "one-melody-one-org-prod"
}

variable "lake_bucket_name" {
  type        = string
  description = "Private bucket for the activity data lake (raw listening events)"
  default     = "one-melody-one-org-lake"
}

variable "temp_bucket_expiration_days" {
  type        = number
  description = "Days before temporary raw uploads expire"
  default     = 7
}

variable "lake_glacier_after_days" {
  type        = number
  description = "Days before lake objects transition to Glacier Instant Retrieval"
  default     = 365
}
