variable "project_name" {
  type    = string
  default = "ledgerpulse"
}

variable "environment" {
  type    = string
  default = "prod"
}

variable "aws_region" {
  type    = string
  default = "us-east-1"
}

variable "vpc_id" {
  type        = string
  description = "Target VPC ID for RDS and ECS Fargate"
}

variable "private_subnet_ids" {
  type        = list(string)
  description = "Private subnets for ECS tasks and RDS"
}

variable "container_image" {
  type        = string
  description = "Immutable ECR image URI for LedgerPulse"
}

variable "db_password" {
  type        = string
  sensitive   = true
  description = "PostgreSQL master password"
}

variable "github_repository" {
  type        = string
  default     = "DevYuriVieira/LedgerPulse"
  description = "GitHub repository allowed to assume the OIDC deploy role"
}
