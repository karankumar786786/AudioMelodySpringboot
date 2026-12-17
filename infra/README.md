# AudioMelody Infrastructure (Terraform)

Multi-environment AWS infrastructure for the AudioMelody platform in region **`ap-south-1`** (Mumbai).

---

## 📁 Repository Layout

```
infra/
├── environments/
│   ├── neon/           # Neon project "one-melody": Object Storage buckets (temp + production) and the S3 key pair
│   └── production/     # AWS: VPC, EC2s (core & processing), EIPs, security group, server IAM roles
└── modules/
    ├── compute/        # Reusable VPC, Subnets, Security Group, Key Pair, EC2, Elastic IPs
    └── server_roles/   # One IAM role + instance profile per EC2 server
```

File storage is **Neon Object Storage** (S3-compatible), not AWS S3. The database stays on Aiven
Postgres for both dev and prod; the Postgres that Neon creates with the project is unused.

---

## 🚀 Environments

### 1. `neon` Environment
Creates the Neon project `one-melody` in `aws-ap-southeast-1` with:
- `one-melody-temp`: private bucket for raw uploads (presigned PUT from admin and the app).
- `one-melody-production`: `public_read` bucket for processed audio, video and HLS/DASH files.
  The access level can't be changed later; a new bucket is needed to change it.
- `one-melody-services`: a `storage:read` + `storage:write` credential (the S3 key pair for core and processing).

State is local (`terraform.tfstate`, gitignored, and it holds the S3 secret key). The Neon API key
is in Infisical at `prod` `/terraform` as `NEON_API_KEY`:

```bash
cd infra/environments/neon
terraform init
infisical run --env=prod --path=/terraform -- terraform apply
terraform output -raw secret_access_key   # AWS_SECRET_ACCESS_KEY, goes to Infisical
```

Neon needs path-style S3 requests and an endpoint override, so every client sets
`AWS_ENDPOINT_URL_S3` plus `forcePathStyle` (`coreEngine` `S3Clients`, `audioProcessing/lib/s3`).
Neon stores lifecycle rules but does not run them, so nothing auto-expires the temp bucket (AWS
used to expire it after 7 days). Raw uploads are removed only when a job is cancelled or a song or
short is deleted; successful uploads stay until cleaned up by hand.

### 2. `production` Environment
Provisions the entire production stack:
- **Networking**: VPC (`10.0.0.0/16`), Internet Gateway, 2 multi-AZ public subnets (`ap-south-1a`, `ap-south-1b`), route tables.
- **Security**: Security group opening SSH (22), HTTP (80), HTTPS (443), and Spring Boot app (8080).
- **Key Pair**: 1 shared key pair (`audiomelody-ec2-key.pem` & `.pub`).
- **Compute**: 2 EC2 instances launched with comma-separated types (`core` and `processing`).
- **Elastic IPs**: 2 EIPs attached to `core` and `processing`.
- **Remote State**: `s3://oneorgmeterraformbackup/production/terraform.tfstate`
- **Commands**:
  ```bash
  cd infra/environments/production
  terraform init
  terraform plan
  terraform apply
  ```
