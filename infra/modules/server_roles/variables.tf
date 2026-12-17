variable "project_name" {
  type        = string
  description = "Project identifier used in IAM names and tags"
}

variable "runtime_environment" {
  type        = string
  description = "Environment name in the role names (prod for production)"
  default     = "prod"
}

variable "servers" {
  type        = list(string)
  description = "Servers that get an IAM role + instance profile"
  default     = ["core", "processing"]
}
