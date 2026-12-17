output "core_url" {
  description = "coreEngine on Render (CNAME core_domains here)"
  value       = render_web_service.core.url
}

output "processing_url" {
  description = "audioProcessing on Render (CNAME processing_domains here)"
  value       = render_web_service.processing.url
}

output "web_deployment_url" {
  value = vercel_deployment.web.url
}

output "admin_deployment_url" {
  value = vercel_deployment.admin.url
}
