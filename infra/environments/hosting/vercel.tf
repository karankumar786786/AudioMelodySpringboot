# Web player aur admin pehle se Vercel pe hain (GitHub se jude). Terraform unhe import karta hai
# aur sirf production branch + env vars sambhalta hai. Env vars Infisical prod /web aur /admin se.

import {
  to = vercel_project.web
  identity = {
    project_id = var.web_project_id
    team_id    = var.vercel_team_id
  }
}

import {
  to = vercel_project.admin
  identity = {
    project_id = var.admin_project_id
    team_id    = var.vercel_team_id
  }
}

resource "vercel_project" "web" {
  name           = "audio-melody-springboot"
  framework      = "nextjs"
  root_directory = "audioFrontend"
  # Build tabhi karo jab is commit me isi site ka folder badla ho (exit 0 = skip, 1 = build).
  # Free plan ki daily build limit sirf backend wale commits pe khatam na ho.
  ignore_command = "git diff --quiet HEAD^ HEAD -- ."

  # Ye settings Vercel me jaise hain waise hi (warna import ke baad Terraform inhe "unknown" maan ke chhedta)
  build_machine_type = "basic"
  resource_config = {
    fluid                    = true
    function_default_regions = ["iad1"]
  }
  git_provider_options = {
    create_deployments         = false
    repository_dispatch_events = false
  }

  git_repository = {
    type              = "github"
    repo              = var.repo
    production_branch = var.branch
  }

  # Import kiya hua project galti se delete na ho
  lifecycle {
    prevent_destroy = true
  }
}

resource "vercel_project" "admin" {
  name           = "audio-melody-springboot-ewzq"
  framework      = "nextjs"
  root_directory = "adminFrontend"
  # Build tabhi karo jab is commit me isi site ka folder badla ho (exit 0 = skip, 1 = build).
  # Free plan ki daily build limit sirf backend wale commits pe khatam na ho.
  ignore_command = "git diff --quiet HEAD^ HEAD -- ."

  # Ye settings Vercel me jaise hain waise hi (warna import ke baad Terraform inhe "unknown" maan ke chhedta)
  build_machine_type = "basic"
  resource_config = {
    fluid                    = true
    function_default_regions = ["iad1"]
  }
  git_provider_options = {
    create_deployments         = false
    repository_dispatch_events = false
  }

  git_repository = {
    type              = "github"
    repo              = var.repo
    production_branch = var.branch
  }

  lifecycle {
    prevent_destroy = true
  }
}

data "infisical_secrets" "web" {
  workspace_id = var.infisical_project_id
  env_slug     = "prod"
  folder_path  = "/web"
}

data "infisical_secrets" "admin" {
  workspace_id = var.infisical_project_id
  env_slug     = "prod"
  folder_path  = "/admin"
}

locals {
  # NEXT_PUBLIC_* browser me jaate hi hain, unhe sensitive banane ka fayda nahi (aur Vercel UI me dikhte rahenge).
  # Baaki (jaise Algolia admin key) sensitive: Vercel API se kabhi wapas nahi padhe ja sakte.
  vercel_env = {
    web   = data.infisical_secrets.web.secrets
    admin = data.infisical_secrets.admin.secrets
  }
  vercel_vars = {
    for app, secrets in local.vercel_env : app => [
      for key, s in secrets : {
        key       = key
        value     = s.value
        sensitive = !startswith(key, "NEXT_PUBLIC_")
        target    = ["production", "preview"]
      }
    ]
  }
}

resource "vercel_project_environment_variables" "web" {
  project_id = vercel_project.web.id
  variables  = local.vercel_vars.web
}

resource "vercel_project_environment_variables" "admin" {
  project_id = vercel_project.admin.id
  variables  = local.vercel_vars.admin
}

# NEXT_PUBLIC_* build ke waqt bundle me jaate hain - env badle to naya production deploy chahiye
resource "vercel_deployment" "web" {
  project_id = vercel_project.web.id
  ref        = var.branch
  production = true

  lifecycle {
    replace_triggered_by = [vercel_project_environment_variables.web]
  }
}

resource "vercel_deployment" "admin" {
  project_id = vercel_project.admin.id
  ref        = var.branch
  production = true

  lifecycle {
    replace_triggered_by = [vercel_project_environment_variables.admin]
  }
}
