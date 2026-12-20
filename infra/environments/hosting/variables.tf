# ---------- Git ----------
variable "repo" {
  type        = string
  description = "GitHub repository (owner/name) that Vercel builds from"
  default     = "karankumar786786/AudioMelodySpringboot"
}

variable "branch" {
  type        = string
  description = "Branch that production deploys follow"
  default     = "main"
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
