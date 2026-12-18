########################################
# 1. Temporary uploads bucket (private; browser/app uploads via presigned PUT)
########################################

resource "aws_s3_bucket" "temp" {
  bucket = var.temp_bucket_name

  tags = {
    Name = var.temp_bucket_name
    Type = "temporary"
  }
}

resource "aws_s3_bucket_ownership_controls" "temp" {
  bucket = aws_s3_bucket.temp.id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_public_access_block" "temp" {
  bucket = aws_s3_bucket.temp.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "temp" {
  bucket = aws_s3_bucket.temp.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_cors_configuration" "temp" {
  bucket = aws_s3_bucket.temp.id

  cors_rule {
    allowed_headers = ["*"]
    allowed_methods = ["GET", "HEAD", "PUT", "POST", "DELETE"]
    allowed_origins = ["*"]
    expose_headers  = ["ETag", "x-amz-server-side-encryption", "x-amz-request-id", "x-amz-id-2"]
    max_age_seconds = 3600
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "temp" {
  bucket = aws_s3_bucket.temp.id

  rule {
    id     = "auto-expire-temporary-files"
    status = "Enabled"

    filter {}

    expiration {
      days = var.temp_bucket_expiration_days
    }

    abort_incomplete_multipart_upload {
      days_after_initiation = 2
    }
  }
}

########################################
# 2. Production media bucket (public-read via bucket policy; HLS/DASH + shorts)
########################################

resource "aws_s3_bucket" "production" {
  bucket = var.production_bucket_name

  tags = {
    Name = var.production_bucket_name
    Type = "production"
  }
}

resource "aws_s3_bucket_ownership_controls" "production" {
  bucket = aws_s3_bucket.production.id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_public_access_block" "production" {
  bucket = aws_s3_bucket.production.id

  block_public_acls       = true
  ignore_public_acls      = true
  block_public_policy     = false
  restrict_public_buckets = false
}

resource "aws_s3_bucket_policy" "production_public_read" {
  bucket = aws_s3_bucket.production.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "PublicReadGetObject"
        Effect    = "Allow"
        Principal = "*"
        Action    = "s3:GetObject"
        Resource  = "${aws_s3_bucket.production.arn}/*"
      }
    ]
  })

  depends_on = [
    aws_s3_bucket_public_access_block.production,
    aws_s3_bucket_ownership_controls.production,
  ]
}

resource "aws_s3_bucket_server_side_encryption_configuration" "production" {
  bucket = aws_s3_bucket.production.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_cors_configuration" "production" {
  bucket = aws_s3_bucket.production.id

  cors_rule {
    allowed_headers = ["*"]
    allowed_methods = ["GET", "HEAD"]
    allowed_origins = ["*"]
    expose_headers  = ["ETag", "Accept-Ranges", "Content-Range", "Content-Length"]
    max_age_seconds = 3600
  }
}

resource "aws_s3_bucket_versioning" "production" {
  bucket = aws_s3_bucket.production.id

  versioning_configuration {
    status = "Enabled"
  }
}

########################################
# 3. Activity data lake bucket (private; raw activity.v1 JSONL.gz archives)
########################################

resource "aws_s3_bucket" "lake" {
  bucket = var.lake_bucket_name

  tags = {
    Name = var.lake_bucket_name
    Type = "data-lake"
  }
}

resource "aws_s3_bucket_ownership_controls" "lake" {
  bucket = aws_s3_bucket.lake.id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_public_access_block" "lake" {
  bucket = aws_s3_bucket.lake.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "lake" {
  bucket = aws_s3_bucket.lake.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "lake" {
  bucket = aws_s3_bucket.lake.id

  rule {
    id     = "glacier-after-a-year"
    status = "Enabled"

    filter {
      prefix = "lake/"
    }

    transition {
      days          = var.lake_glacier_after_days
      storage_class = "GLACIER_IR"
    }
  }

  rule {
    id     = "abort-incomplete-uploads"
    status = "Enabled"

    filter {}

    abort_incomplete_multipart_upload {
      days_after_initiation = 2
    }
  }
}
