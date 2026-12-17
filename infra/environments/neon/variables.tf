variable "project_name" {
  type        = string
  description = "Neon project name"
  default     = "one-melody"
}

variable "org_id" {
  type        = string
  description = "Neon organization that owns the project"
  default     = "org-square-credit-93171521"
}

variable "region_id" {
  type        = string
  description = "Neon region; must be one that has Object Storage"
  default     = "aws-ap-southeast-1"
}

variable "temp_bucket_name" {
  type        = string
  description = "Private bucket for raw uploads before processing"
  default     = "one-melody-temp"
}

variable "production_bucket_name" {
  type        = string
  description = "Public-read bucket that serves processed audio, video and HLS files"
  default     = "one-melody-production"
}

variable "lake_bucket_name" {
  type        = string
  description = "Private bucket for the activity data lake (raw listening events)"
  default     = "one-melody-lake"
}
