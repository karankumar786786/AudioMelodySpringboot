# Har EC2 server ka ek IAM role + instance profile (abhi koi policy nahi; files Neon Object Storage me hain).
# Secrets ab Infisical me hain (infra/SECRETS.md) - AWS Secrets Manager hata diya gaya.

data "aws_iam_policy_document" "ec2_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "server" {
  for_each = toset(var.servers)

  name               = "${var.project_name}-${var.runtime_environment}-${each.key}-server"
  description        = "EC2 instance role for the ${each.key} server"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

resource "aws_iam_instance_profile" "server" {
  for_each = toset(var.servers)

  name = aws_iam_role.server[each.key].name
  role = aws_iam_role.server[each.key].name
}
