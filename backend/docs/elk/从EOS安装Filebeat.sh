#!/usr/bin/env bash
set -Eeuo pipefail

readonly INSTALLER_URL='https://eos.ecso.jsxz-1.cmecloud.cn/docs/scripts/install-company-filebeat.run'
readonly INSTALLER_SHA256='aec65bbb5f401000f58ea1a68852a187ed67f878d06621c2d5147ef00b47ff33'
readonly VERIFY_SCRIPT='/data/filebeat/ops/verify-filebeat.sh'

WORK_DIR=
INSTALLER=

log() {
  printf '[company-filebeat-bootstrap] %s\n' "$*"
}

die() {
  printf '[company-filebeat-bootstrap] ERROR: %s\n' "$*" >&2
  exit 1
}

cleanup() {
  rc=$?
  case "${WORK_DIR:-}" in
    /tmp/company-filebeat-bootstrap.*) rm -rf -- "$WORK_DIR" || true ;;
  esac
  if [ "$rc" -ne 0 ]; then
    printf '[company-filebeat-bootstrap] result=error exit_code=%s\n' "$rc" >&2
  fi
  trap - EXIT
  exit "$rc"
}
trap cleanup EXIT

[ "${EUID}" -eq 0 ] || die 'must run as root'
for tool in awk bash chmod mktemp rm sha256sum; do
  command -v "$tool" >/dev/null 2>&1 || die "required command is missing: $tool"
done

umask 077
WORK_DIR=$(mktemp -d /tmp/company-filebeat-bootstrap.XXXXXX)
INSTALLER=$WORK_DIR/install-company-filebeat.run

downloaded=0
if command -v curl >/dev/null 2>&1; then
  log "downloading with curl: $INSTALLER_URL"
  if curl --fail --location --show-error --silent \
    --proto '=https' --proto-redir '=https' \
    --connect-timeout 15 --max-time 900 --retry 3 --retry-delay 2 \
    --output "$INSTALLER" "$INSTALLER_URL"; then
    downloaded=1
  else
    log 'curl failed; trying wget if available'
    rm -f -- "$INSTALLER"
  fi
fi

if [ "$downloaded" -eq 0 ] && command -v wget >/dev/null 2>&1; then
  log "downloading with wget: $INSTALLER_URL"
  if wget --https-only --timeout=30 --tries=3 \
    --output-document="$INSTALLER" "$INSTALLER_URL"; then
    downloaded=1
  else
    rm -f -- "$INSTALLER"
  fi
fi

[ "$downloaded" -eq 1 ] || die 'download failed: neither curl nor wget completed successfully'
[ -s "$INSTALLER" ] || die 'downloaded installer is empty'

actual_sha256=$(sha256sum "$INSTALLER" | awk '{print tolower($1)}')
[ "$actual_sha256" = "$INSTALLER_SHA256" ] || \
  die "installer SHA-256 mismatch: expected=$INSTALLER_SHA256 actual=$actual_sha256"
chmod 0700 "$INSTALLER"
log "download verified: sha256=$actual_sha256"

log 'running Filebeat installer'
bash "$INSTALLER" || die 'installer returned a non-zero exit code'

[ -x "$VERIFY_SCRIPT" ] || die "verification script is missing: $VERIFY_SCRIPT"
log 'running independent post-install verification'
bash "$VERIFY_SCRIPT" || die 'post-install verification failed'

log 'result=success root=/data/filebeat service=company-filebeat.service'
