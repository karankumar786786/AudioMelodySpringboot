# coreEngine aur audioProcessing: Render pe Docker web services, repo ke Dockerfile se build.
# Container ko sirf Infisical ki machine identity milti hai; baaki saare secrets entrypoint.sh
# start pe Infisical (prod) se laata hai. Isliye Render me koi asli secret copy nahi hota.

locals {
  repo_url = "https://github.com/${var.repo}"

  # entrypoint.sh in se Infisical login karta hai
  infisical_env = {
    INFISICAL_UNIVERSAL_AUTH_CLIENT_ID     = { value = var.infisical_client_id }
    INFISICAL_UNIVERSAL_AUTH_CLIENT_SECRET = { value = var.infisical_client_secret }
    INFISICAL_PROJECT_ID                   = { value = var.infisical_project_id }
    INFISICAL_DOMAIN                       = { value = var.infisical_host }
    INFISICAL_ENV                          = { value = "prod" }
  }
}

resource "render_web_service" "core" {
  name              = "one-melody-core"
  plan              = var.render_plan
  region            = var.render_region
  health_check_path = "/actuator/health"

  runtime_source = {
    docker = {
      repo_url        = local.repo_url
      branch          = var.branch
      context         = "."
      dockerfile_path = "./coreEngine/Dockerfile"
      auto_deploy     = true
      # GitHub Actions ke tests pass hon tabhi deploy (fail = purana version chalta rehta hai)
      auto_deploy_trigger = "checksPass"
      # Sirf core ka code badle tabhi naya build (free plan ke build minutes bachte hain)
      build_filter = {
        paths = ["coreEngine/**", "communication/**", "pom.xml"]
      }
    }
  }

  env_vars = merge(local.infisical_env, {
    INFISICAL_PATH = { value = "/core" }
    # 512 MB free instance: heap ko container RAM ka 70% tak jaane do, SerialGC kam memory leta hai
    JAVA_TOOL_OPTIONS = { value = "-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -XX:TieredStopAtLevel=1" }
    # Aiven Kafka apne CA se sign hai: Render secret file /etc/secrets/ca.pem pe milti hai
    KAFKA_SSL_TRUSTSTORE_TYPE     = { value = "PEM" }
    KAFKA_SSL_TRUSTSTORE_LOCATION = { value = "/etc/secrets/ca.pem" }
  })

  secret_files = {
    "ca.pem" = { content = base64decode(var.kafka_ca_pem_b64) }
  }

  custom_domains = [for d in var.core_domains : { name = d }]

  # Free plan pe provider har update me maintenance_mode bhejta hai aur Render mana kar deta hai
  # (render-oss/terraform-provider-render#80, fix PR #105 abhi merge nahi hua). Isliye create ke
  # baad Terraform is service ko update nahi karta: badlaav Render dashboard ya API se karo.
  # Paid plan pe jao ya provider fix aaye to ye lifecycle hata dena.
  lifecycle {
    ignore_changes = all
  }
}

resource "render_web_service" "processing" {
  name              = "one-melody-processing"
  plan              = var.render_plan
  region            = var.render_region
  health_check_path = "/health"

  runtime_source = {
    docker = {
      repo_url            = local.repo_url
      branch              = var.branch
      context             = "./audioProcessing"
      dockerfile_path     = "./audioProcessing/Dockerfile"
      auto_deploy         = true
      auto_deploy_trigger = "checksPass"
      build_filter = {
        paths = ["audioProcessing/**"]
      }
    }
  }

  env_vars = merge(local.infisical_env, {
    INFISICAL_PATH = { value = "/processing" }
  })

  custom_domains = length(var.processing_domains) > 0 ? [for d in var.processing_domains : { name = d }] : null

  # Free plan pe provider har update me maintenance_mode bhejta hai aur Render mana kar deta hai
  # (render-oss/terraform-provider-render#80, fix PR #105 abhi merge nahi hua). Isliye create ke
  # baad Terraform is service ko update nahi karta: badlaav Render dashboard ya API se karo.
  # Paid plan pe jao ya provider fix aaye to ye lifecycle hata dena.
  lifecycle {
    ignore_changes = all
  }
}
