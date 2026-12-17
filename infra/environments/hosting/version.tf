terraform {
  # vercel_project ka import block (identity) 1.12+ maangta hai
  required_version = ">= 1.12.0"

  required_providers {
    render = {
      source  = "render-oss/render"
      version = "~> 1.9"
    }
    vercel = {
      source  = "vercel/vercel"
      version = "~> 5.33"
    }
    infisical = {
      source  = "infisical/infisical"
      version = "~> 0.20"
    }
  }

  # State local hai (terraform.tfstate, gitignored). Isme Vercel env ki values aur Infisical
  # identity ka secret hota hai - repo me kabhi mat daalna.
}
