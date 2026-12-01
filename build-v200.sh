#!/usr/bin/env bash
# v2.0.0 build session env — per APK-ERROR-CHECKLIST: JAVA_TOOL_OPTIONS is
# NOT inherited between sessions; rebuild it programmatically from the
# CURRENT $https_proxy (proxy credentials are never written to disk files
# other than this transient script's process env — values come from the
# environment at run time, not from literals here).
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME=/home/hatch/build-tools-env/jdk21
export ANDROID_HOME=/home/hatch/build-tools-env/sdk
export GRADLE_USER_HOME="$PWD/.gradle-home-v121"

# Parse https_proxy (http://user:pass@host:port) without echoing secrets.
PROXY_URL="${https_proxy:-${HTTPS_PROXY:-}}"
if [ -n "$PROXY_URL" ]; then
  NO_SCHEME="${PROXY_URL#*://}"
  USERPASS="${NO_SCHEME%@*}"
  HOSTPORT="${NO_SCHEME#*@}"
  P_HOST="${HOSTPORT%:*}"
  P_PORT="${HOSTPORT#*:}"
  P_USER="${USERPASS%:*}"
  P_PASS="${USERPASS#*:}"
  export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true -Dhttp.proxyHost=$P_HOST -Dhttp.proxyPort=$P_PORT -Dhttps.proxyHost=$P_HOST -Dhttps.proxyPort=$P_PORT -Dhttp.proxyUser=$P_USER -Dhttp.proxyPassword=$P_PASS -Dhttps.proxyUser=$P_USER -Dhttps.proxyPassword=$P_PASS"
  export GRADLE_OPTS="-Djava.net.preferIPv4Stack=true"
else
  export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true"
fi

# Egress CA may have rotated since the last session: compare fingerprints
# and import the current CA into the JDK cacerts if it is missing.
CA_FILE=/etc/ssl/certs/hatch-egress-ca.pem
if [ -f "$CA_FILE" ]; then
  CA_FP=$("$JAVA_HOME/bin/keytool" -printcert -file "$CA_FILE" 2>/dev/null | grep -i "SHA256:" | head -1 | sed 's/.*SHA256: *//')
  if ! "$JAVA_HOME/bin/keytool" -list -cacerts -storepass changeit 2>/dev/null | grep -qi "$(echo "$CA_FP" | cut -c1-20)"; then
    ALIAS="hatch-egress-$(date +%s)"
    echo "Importing current egress CA as $ALIAS"
    "$JAVA_HOME/bin/keytool" -importcert -noprompt -trustcacerts -alias "$ALIAS" \
      -file "$CA_FILE" -keystore "$JAVA_HOME/lib/security/cacerts" -storepass changeit
  fi
fi

./gradlew :backend:test :app:assembleRelease --max-workers=2 2>&1 | tail -30
