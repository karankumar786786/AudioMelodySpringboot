terraform {
  required_version = ">= 1.5.0"

  required_providers {
    neon = {
      source = "neondatabase/neon"
      # Bucket aur service_credential abhi sirf beta provider me hain
      version = "0.19.0-beta.5"
    }
  }

  # State local hai (terraform.tfstate, gitignored). Isme S3 secret key hai - repo me mat daalna.
}
