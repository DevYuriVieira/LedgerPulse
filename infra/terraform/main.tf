module "s3" {
  source       = "./modules/s3"
  project_name = var.project_name
  environment  = var.environment
}

module "sqs" {
  source           = "./modules/sqs"
  project_name     = var.project_name
  environment      = var.environment
  input_bucket_arn = module.s3.input_bucket_arn
}

resource "aws_s3_bucket_notification" "statement_uploaded" {
  bucket = module.s3.input_bucket_id

  queue {
    queue_arn     = module.sqs.queue_arn
    events        = ["s3:ObjectCreated:*"]
    filter_suffix = ".csv"
  }

  depends_on = [module.sqs]
}

module "rds" {
  source             = "./modules/rds"
  project_name       = var.project_name
  environment        = var.environment
  vpc_id             = var.vpc_id
  private_subnet_ids = var.private_subnet_ids
  db_password        = var.db_password
}

module "iam" {
  source              = "./modules/iam"
  project_name        = var.project_name
  environment         = var.environment
  aws_region          = var.aws_region
  input_bucket_arn    = module.s3.input_bucket_arn
  output_bucket_arn   = module.s3.output_bucket_arn
  queue_arn           = module.sqs.queue_arn
  dlq_arn             = module.sqs.dlq_arn
  db_password_ssm_arn = module.rds.db_password_ssm_arn
  github_repository   = var.github_repository
}

module "ecs" {
  source              = "./modules/ecs"
  project_name        = var.project_name
  environment         = var.environment
  aws_region          = var.aws_region
  vpc_id              = var.vpc_id
  private_subnet_ids  = var.private_subnet_ids
  container_image     = var.container_image
  execution_role_arn  = module.iam.ecs_execution_role_arn
  task_role_arn       = module.iam.ecs_task_role_arn
  input_bucket_name   = module.s3.input_bucket_name
  output_bucket_name  = module.s3.output_bucket_name
  queue_url           = module.sqs.queue_url
  queue_name          = module.sqs.queue_name
  dlq_url             = module.sqs.dlq_url
  db_endpoint         = module.rds.db_endpoint
  db_password_ssm_arn = module.rds.db_password_ssm_arn
}

resource "aws_security_group_rule" "rds_ingress_from_ecs" {
  type                     = "ingress"
  description              = "Allow PostgreSQL 5432 strictly from LedgerPulse ECS Fargate tasks"
  from_port                = 5432
  to_port                  = 5432
  protocol                 = "tcp"
  security_group_id        = module.rds.security_group_id
  source_security_group_id = module.ecs.security_group_id
}
