# Saare keys Infisical prod /terraform se env vars ban ke aate hain, kabhi file me nahi:
#   infisical run --env=prod --path=/terraform -- terraform apply
#
#   RENDER_API_KEY, RENDER_OWNER_ID      -> render provider khud padhta hai
#   VERCEL_API_TOKEN                     -> vercel provider khud padhta hai
#   TF_VAR_infisical_client_id / _secret -> machine identity (neeche infisical provider + Render containers)

# Deploy pura hone ka intezaar nahi (core ka Maven build lamba hai); status Render dashboard pe dikhta hai
provider "render" {
  wait_for_deploy_completion = false
}

provider "vercel" {
  team = var.vercel_team_id
}

# Terraform Infisical ko sirf PADHTA hai (Vercel env ke liye). Infisical ka setup Terraform me nahi hai.
provider "infisical" {
  host = var.infisical_host
  auth = {
    universal = {
      client_id     = var.infisical_client_id
      client_secret = var.infisical_client_secret
    }
  }
}
