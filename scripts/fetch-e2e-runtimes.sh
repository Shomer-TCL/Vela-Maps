#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
base=https://github.com/PimpinPumpkin/Vela/releases/download
cronet=$(sed -n 's/^vela\.cronetVersion=//p' gradle.properties)
if [ "$cronet" != 155.0.8059.16 ]; then
  echo "Update the pinned Cronet artifact and digest together." >&2
  exit 1
fi
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
install -d core/libs app/libs
while read -r tag path digest; do
  if printf '%s  %s\n' "$digest" "$path" | sha256sum --check --status; then
    echo "Verified cached $path"
    continue
  fi
  file="$scratch/$(basename "$path")"
  curl --fail --location --silent --show-error --retry 3 -o "$file" "$base/$tag/$(basename "$path")"
  printf '%s  %s\n' "$digest" "$file" | sha256sum --check --strict
  mv -f "$file" "$path"
done <<'ASSETS'
obf-runtime core/libs/gnu-trove-osmand.jar f485614b9407f27a4777910604fe494f49a4541438cb7f7c24df54eb2a988cd7
obf-runtime core/libs/kxml2-vela.jar 5143e831f3b887a17aed12d8ec948e297081c79c93ce46e04fff1fbf9aa31dab
obf-runtime core/libs/osmand-java.jar 6583dc3df3739337c1b20a8dfd69816aa7ec60414d004feddcae3865524ea698
obf-runtime core/libs/osmand-shared-jvm.jar 2154b9d6372e0a1f9454dc9e3604bf1124e44fb1a87fc033135ec76b5cd0de36
tts-runtime app/libs/sherpa-onnx-1.13.3.aar 243ad797a3b6e75ebbeaf7a2ab4aec0777e7d71b730685abb762a120940b07b6
cronet-runtime app/libs/cronet-155.0.8059.16.aar 6879172bc9bb86265605b3a9876b0958961fba934941ec98ebb9fb7da52deee9
ASSETS
