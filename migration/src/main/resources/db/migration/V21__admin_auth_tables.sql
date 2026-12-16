-- Admin login ab coreEngine me hai aur Redis sirf cache ke liye hai, isliye admin ke sessions aur OTP
-- Postgres me. Asli token kabhi save nahi hote, sirf unka SHA-256 hash (DB leak ho to bhi login nahi milega).

-- Access session: 7 din, har request pe aage badhta hai (sliding). public_id = session list / revoke ke liye.
CREATE TABLE IF NOT EXISTS admin_sessions (
    public_id        VARCHAR(64)  PRIMARY KEY,
    token_hash       VARCHAR(64)  NOT NULL UNIQUE,
    admin_id         VARCHAR(255) NOT NULL REFERENCES admin_users(id) ON DELETE CASCADE,
    ip_address       VARCHAR(100),
    user_agent       VARCHAR(255),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_activity_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at       TIMESTAMPTZ  NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_admin_sessions_admin ON admin_sessions(admin_id);
CREATE INDEX IF NOT EXISTS idx_admin_sessions_expires ON admin_sessions(expires_at);

-- Refresh session: 30 din, ek access session se juda; refresh pe dono naye (rotation).
CREATE TABLE IF NOT EXISTS admin_refresh_sessions (
    token_hash        VARCHAR(64)  PRIMARY KEY,
    session_public_id VARCHAR(64),
    admin_id          VARCHAR(255) NOT NULL REFERENCES admin_users(id) ON DELETE CASCADE,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at        TIMESTAMPTZ  NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_admin_refresh_admin ON admin_refresh_sessions(admin_id);

-- Login / register ka OTP: har email ka ek pending OTP (10 min), temp token se verify.
CREATE TABLE IF NOT EXISTS admin_otps (
    email           VARCHAR(255) PRIMARY KEY,
    otp_hash        VARCHAR(64)  NOT NULL,
    temp_token_hash VARCHAR(64)  NOT NULL UNIQUE,
    purpose         VARCHAR(20)  NOT NULL,          -- LOGIN | REGISTER
    user_name       VARCHAR(255),                   -- REGISTER ke liye
    role            VARCHAR(50),                    -- REGISTER ke liye (pehla admin SUPER_ADMIN)
    failed_attempts INT          NOT NULL DEFAULT 0,
    expires_at      TIMESTAMPTZ  NOT NULL
);
