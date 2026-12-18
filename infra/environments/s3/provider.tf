# Credentials ~/.aws/credentials ya AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY env se aate hain.
provider "aws" {
  region = var.aws_region

  default_tags {
    tags = {
      Project   = var.project_name
      ManagedBy = "Terraform"
    }
  }
}
