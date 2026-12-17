# Neon sirf Object Storage ke liye hai. Database Aiven pe hi hai (dev + prod),
# project ke saath jo default Postgres banta hai woh use nahi hota (idle me scale-to-zero).
resource "neon_project" "this" {
  name      = var.project_name
  org_id    = var.org_id
  region_id = var.region_id
}

# Raw uploads (admin + app shorts). Private: sirf presigned URL se PUT hota hai.
resource "neon_bucket" "temp" {
  project_id = neon_project.this.id
  branch_id  = neon_project.this.branch.id
  name       = var.temp_bucket_name
}

# Processed files. public_read: web aur app seedha URL se stream karte hain.
# Access level baad me badal nahi sakta - naya bucket banana padega.
resource "neon_bucket" "production" {
  project_id   = neon_project.this.id
  branch_id    = neon_project.this.branch.id
  name         = var.production_bucket_name
  access_level = "public_read"
}

# Data lake: activity.v1 ke raw events (listening history). Private - kabhi public nahi,
# sirf service key se padha/likha jaata hai. assets/docs/activity-lake-plan.md
resource "neon_bucket" "lake" {
  project_id = neon_project.this.id
  branch_id  = neon_project.this.branch.id
  name       = var.lake_bucket_name
}

# Services ka S3 key pair (core + processing dono yahi use karte hain).
resource "neon_service_credential" "services" {
  project_id = neon_project.this.id
  branch_id  = neon_project.this.branch.id
  name       = "one-melody-services"
  scopes     = ["storage:read", "storage:write"]
}
