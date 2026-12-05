output "input_bucket_name" {
  value = module.s3.input_bucket_name
}

output "output_bucket_name" {
  value = module.s3.output_bucket_name
}

output "reconciliation_queue_url" {
  value = module.sqs.queue_url
}

output "reconciliation_dlq_url" {
  value = module.sqs.dlq_url
}

output "rds_endpoint" {
  value = module.rds.db_endpoint
}

output "ecr_repository_url" {
  value = module.ecs.ecr_repository_url
}

output "ecs_cluster_name" {
  value = module.ecs.cluster_name
}

output "ecs_service_name" {
  value = module.ecs.service_name
}

output "github_oidc_deploy_role_arn" {
  value = module.iam.github_deploy_role_arn
}
