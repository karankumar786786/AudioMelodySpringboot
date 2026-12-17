# ---------- Git ----------
variable "repo" {
  type        = string
  description = "GitHub repository (owner/name) that Render and Vercel build from"
  default     = "karankumar786786/AudioMelodySpringboot"
}

variable "branch" {
  type        = string
  description = "Branch that production deploys follow"
  default     = "main-simple"
}

# ---------- Infisical ----------
variable "infisical_host" {
  type    = string
  default = "https://eu.infisical.com"
}

variable "infisical_project_id" {
  type        = string
  description = "One Melody Infisical project"
  default     = "b8a8792b-fad7-4700-a23d-1e9babb1ca8a"
}

variable "infisical_client_id" {
  type        = string
  description = "Machine identity (prod read-only). From TF_VAR_infisical_client_id in Infisical prod /terraform"
  sensitive   = true
}

variable "infisical_client_secret" {
  type        = string
  description = "Machine identity client secret. From TF_VAR_infisical_client_secret in Infisical prod /terraform"
  sensitive   = true
}

# ---------- Render (core + processing) ----------
variable "kafka_ca_pem_b64" {
  type        = string
  description = "Aiven Kafka CA certificate (PEM, base64). From TF_VAR_kafka_ca_pem_b64 in Infisical prod /terraform"
}

variable "render_region" {
  type        = string
  description = "Render region. singapore is closest to the Neon bucket (ap-southeast-1)"
  default     = "singapore"
}

variable "render_plan" {
  type        = string
  description = "Render instance type. free sleeps after 15 min without traffic and has 512 MB RAM"
  default     = "free"
}

variable "core_domains" {
  type        = list(string)
  description = "Custom domains for coreEngine (app API and admin API both live here). Point a CNAME at the onrender.com URL"
  default     = ["api-one-melody.one-org.me", "api-admin-one-melody.one-org.me"]
}

variable "processing_domains" {
  type        = list(string)
  description = "Custom domains for audioProcessing. Empty: Render's free workspace allows only 2 custom domains and core needs both (cookies); processing is only called by core and Inngest, so its onrender.com URL is enough"
  default     = []
}

# ---------- Vercel (web + admin) ----------
variable "vercel_team_id" {
  type    = string
  default = "team_tZl32cHnlJ0OF3A0UpeVE1uB"
}

variable "web_project_id" {
  type        = string
  description = "Existing Vercel project for audioFrontend (audio-melody-springboot)"
  default     = "prj_7zszuUeYwfPj5yFOQfQLoYwIsxOH"
}

variable "admin_project_id" {
  type        = string
  description = "Existing Vercel project for adminFrontend (audio-melody-springboot-ewzq)"
  default     = "prj_Nt2sjhQO1gCpRUexZqNspn7YgwOZ"
}
