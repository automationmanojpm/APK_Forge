#!/usr/bin/env bash
# =============================================================================
# APK Forge — Oracle Cloud Always Free Setup
# Target: Ubuntu 22.04 / 24.04 on Ampere A1 ARM64 (4 OCPU / 24 GB free tier)
#
# What this script does:
#   1. Installs Node.js 22, OpenJDK 17, git, unzip
#   2. Installs Android SDK (cmdline-tools, build-tools 35, platform 35)
#   3. Clones your repo (or uses an existing checkout)
#   4. Installs APK Forge npm dependencies
#   5. Creates apk-forge/server/.env from env.example (skips if already present)
#   6. Installs and enables the apk-forge systemd service
#   7. Opens port 3000 in iptables (OS-level firewall)
#
# Run as your non-root Ubuntu user (the script uses sudo where needed):
#   bash oracle-setup.sh
#
# Configuration — override via environment variables before running:
#   REPO_URL   git clone URL (https or ssh). Leave empty if repo is already at REPO_DIR.
#   REPO_DIR   where to clone into / where the repo already lives. Default: ~/testApp
#   SERVER_PORT  port APK Forge listens on. Default: 3000
# =============================================================================

set -euo pipefail

# ── User-configurable variables ───────────────────────────────────────────────
REPO_URL="${REPO_URL:-}"
REPO_DIR="${REPO_DIR:-$HOME/testApp}"
SERVER_PORT="${SERVER_PORT:-3000}"

# Android SDK
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-/opt/android-sdk}"
# commandlinetools-linux-*_latest.zip version tag from:
#   https://developer.android.com/studio#command-line-tools-only
CMDLINE_TOOLS_VER="11076708"
BUILD_TOOLS_VER="35.0.0"
PLATFORM_VER="android-35"

NODE_MAJOR="22"

# ── Helpers ───────────────────────────────────────────────────────────────────
info()  { echo -e "\033[32m[INFO]\033[0m  $*"; }
warn()  { echo -e "\033[33m[WARN]\033[0m  $*"; }
die()   { echo -e "\033[31m[ERROR]\033[0m $*" >&2; exit 1; }

require_cmd() { command -v "$1" &>/dev/null || die "Required command not found: $1"; }

# ── 1. System packages ────────────────────────────────────────────────────────
info "Updating apt packages..."
sudo apt-get update -qq
sudo apt-get install -y -qq \
  curl wget unzip git \
  openjdk-17-jdk \
  iptables-persistent

info "Installing Node.js $NODE_MAJOR via NodeSource..."
if ! node --version 2>/dev/null | grep -q "^v${NODE_MAJOR}\."; then
  curl -fsSL https://deb.nodesource.com/setup_${NODE_MAJOR}.x | sudo -E bash - 2>/dev/null
  sudo apt-get install -y -qq nodejs
fi

info "Node $(node --version) | npm $(npm --version) | Java $(java -version 2>&1 | awk -F '"' 'NR==1{print $2}')"

# ── 2. Android SDK ────────────────────────────────────────────────────────────
SDKMANAGER="$ANDROID_SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"

if [[ ! -x "$SDKMANAGER" ]]; then
  info "Downloading Android cmdline-tools..."
  sudo mkdir -p "$ANDROID_SDK_ROOT/cmdline-tools"

  TMP_ZIP=$(mktemp /tmp/cmdline-tools-XXXX.zip)
  wget -q \
    "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_VER}_latest.zip" \
    -O "$TMP_ZIP"

  sudo unzip -q "$TMP_ZIP" -d "$ANDROID_SDK_ROOT/cmdline-tools"
  sudo mv "$ANDROID_SDK_ROOT/cmdline-tools/cmdline-tools" \
          "$ANDROID_SDK_ROOT/cmdline-tools/latest"
  rm "$TMP_ZIP"

  # Give the current user ownership so sdkmanager can write without sudo
  sudo chown -R "$(id -u):$(id -g)" "$ANDROID_SDK_ROOT"
fi

export ANDROID_HOME="$ANDROID_SDK_ROOT"
export PATH="$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools"

info "Accepting SDK licenses and installing build tools (this may take a few minutes)..."
yes | "$SDKMANAGER" --licenses > /dev/null 2>&1 || true
"$SDKMANAGER" \
  "platform-tools" \
  "build-tools;$BUILD_TOOLS_VER" \
  "platforms;$PLATFORM_VER"

info "Android SDK ready at $ANDROID_SDK_ROOT"

# ── 3. Repo ───────────────────────────────────────────────────────────────────
if [[ -n "$REPO_URL" ]]; then
  if [[ -d "$REPO_DIR/.git" ]]; then
    info "Pulling latest changes in $REPO_DIR..."
    git -C "$REPO_DIR" pull --ff-only
  else
    info "Cloning $REPO_URL into $REPO_DIR..."
    git clone "$REPO_URL" "$REPO_DIR"
  fi
else
  [[ -d "$REPO_DIR" ]] || die \
    "REPO_DIR='$REPO_DIR' does not exist and REPO_URL is not set.\n" \
    "Either set REPO_URL=https://github.com/you/repo.git or clone the repo manually first."
  info "Using existing repo at $REPO_DIR"
fi

# ── 4. APK Forge npm dependencies ────────────────────────────────────────────
info "Installing APK Forge npm dependencies..."
(cd "$REPO_DIR/apk-forge" && npm install --silent)

# ── 5. .env file ─────────────────────────────────────────────────────────────
ENV_FILE="$REPO_DIR/apk-forge/server/.env"
if [[ ! -f "$ENV_FILE" ]]; then
  cp "$REPO_DIR/apk-forge/server/env.example" "$ENV_FILE"
  # Uncomment and set ANDROID_PROJECT_ROOT automatically
  sed -i "s|^# ANDROID_PROJECT_ROOT=.*|ANDROID_PROJECT_ROOT=$REPO_DIR|" "$ENV_FILE"
  # Set PORT if non-default
  if [[ "$SERVER_PORT" != "3000" ]]; then
    sed -i "s|^PORT=3000|PORT=$SERVER_PORT|" "$ENV_FILE"
  fi
  warn ".env created at $ENV_FILE"
  warn "Edit it to add your signing keys before starting the server."
else
  info ".env already exists at $ENV_FILE — skipping."
fi

# ── 6. systemd service ────────────────────────────────────────────────────────
SERVICE_SRC="$REPO_DIR/apk-forge/deploy/apk-forge.service"
SERVICE_DEST="/etc/systemd/system/apk-forge.service"

if [[ ! -f "$SERVICE_DEST" ]]; then
  info "Installing systemd service..."

  # Generate the service file with resolved paths
  sudo tee "$SERVICE_DEST" > /dev/null <<SERVICE
[Unit]
Description=APK Forge Server
After=network.target

[Service]
Type=simple
User=$(id -un)
WorkingDirectory=$REPO_DIR/apk-forge/server
ExecStart=/usr/bin/npm run start
Restart=on-failure
RestartSec=5
Environment="NODE_ENV=production"
Environment="ANDROID_HOME=$ANDROID_SDK_ROOT"
Environment="PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:$ANDROID_SDK_ROOT/cmdline-tools/latest/bin:$ANDROID_SDK_ROOT/platform-tools"

[Install]
WantedBy=multi-user.target
SERVICE

  sudo systemctl daemon-reload
  sudo systemctl enable apk-forge
  info "systemd service installed and enabled (auto-starts on reboot)."
else
  info "systemd service already installed at $SERVICE_DEST — skipping."
fi

# ── 7. OS firewall (iptables) ────────────────────────────────────────────────
info "Opening TCP port $SERVER_PORT in iptables..."
if ! sudo iptables -C INPUT -p tcp --dport "$SERVER_PORT" -j ACCEPT 2>/dev/null; then
  sudo iptables -I INPUT -p tcp --dport "$SERVER_PORT" -j ACCEPT
  sudo netfilter-persistent save
  info "Port $SERVER_PORT opened and persisted."
else
  info "Port $SERVER_PORT already open in iptables."
fi

# ── Summary ───────────────────────────────────────────────────────────────────
PUBLIC_IP=$(curl -s --max-time 5 ifconfig.me 2>/dev/null || echo "YOUR_VM_IP")

echo ""
info "Setup complete! Next steps:"
echo ""
echo "  1. Add your signing credentials to:"
echo "       $ENV_FILE"
echo ""
echo "  2. Start APK Forge:"
echo "       sudo systemctl start apk-forge"
echo ""
echo "  3. Watch logs:"
echo "       journalctl -u apk-forge -f"
echo ""
echo "  4. IMPORTANT — Oracle Cloud firewall (VCN Security List):"
echo "     Go to: Oracle Cloud Console → Networking → Virtual Cloud Networks"
echo "     → Your VCN → Security Lists → Default Security List"
echo "     → Add Ingress Rule: Source CIDR 0.0.0.0/0, TCP, Destination Port $SERVER_PORT"
echo "     (Without this, the VM's OS firewall change above has no effect externally.)"
echo ""
echo "  5. Optional — HTTPS with Caddy:"
echo "     Point a domain A record at $PUBLIC_IP, then:"
echo "       sudo apt-get install -y caddy"
echo "       sudo nano $REPO_DIR/apk-forge/deploy/Caddyfile"
echo "       sudo caddy run --config $REPO_DIR/apk-forge/deploy/Caddyfile"
echo ""
echo "  APK Forge URL (HTTP):  http://$PUBLIC_IP:$SERVER_PORT"
echo ""
