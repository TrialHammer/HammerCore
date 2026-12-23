#!/usr/bin/env bash
set -euo pipefail

root_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
paper_api_version=${PAPER_API_VERSION:-26.4.1}
case "$paper_api_version" in
  1.21.*) default_coord="${paper_api_version}-R0.1-SNAPSHOT" ;;
  26.4.1) default_coord="26.4.1.build.76-alpha" ;;
  *) default_coord="${PAPER_API_COORD:?Set PAPER_API_COORD for this Paper version}" ;;
esac
paper_api_coord=${PAPER_API_COORD:-$default_coord}

# Nexo's published Maven artifact is API-only and omits its relocated GUI
# library (com.nexomc.libs.gui). Build a provided compile stub that relocates
# triumph-gui into that package so the Nexo catalogue compiles. The stub is
# never bundled; the installed Nexo plugin provides these classes at runtime.
stub_jar="${root_dir}/libs/nexo-gui-api.jar"
if [[ ! -f "${stub_jar}" ]]; then
  triumph_jar="${root_dir}/build-stubs/nexo-gui/triumph-gui-3.2.0-SNAPSHOT.jar"
  if [[ ! -f "${triumph_jar}" ]]; then
    triumph_jar=$(mktemp --suffix=.jar)
    trap 'unlink "$triumph_jar"' EXIT
    base="https://repo.triumphteam.dev/snapshots/dev/triumphteam/triumph-gui/3.2.0-SNAPSHOT"
    ver=$(curl -fsSL "${base}/maven-metadata.xml" | grep -oE '<value>3\.2\.0-[0-9.]+-[0-9]+</value>' | head -1 | sed 's/<[^>]*>//g')
    curl -fsSL "${base}/triumph-gui-${ver}.jar" -o "${triumph_jar}"
  fi
  mkdir -p "$(dirname "${stub_jar}")"
  python3 "${root_dir}/build-stubs/nexo-gui/relocate.py" "${triumph_jar}" "${stub_jar}"
fi

output=${1:-"${root_dir}/dist/HammerCore-1.4.0-${paper_api_version}.jar"}
"$root_dir/gradlew" -p "$root_dir" -PpaperVersion="$paper_api_coord" test build
mkdir -p "$(dirname "$output")"
cp "$root_dir/build/libs/HammerCore-1.4.0-${paper_api_version}.jar" "$output"
printf 'Built %s for Paper %s.\n' "$output" "$paper_api_version"
