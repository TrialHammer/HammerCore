#!/usr/bin/env bash
set -euo pipefail

root_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
paper_api_version=${PAPER_API_VERSION:-26.3}
# Paper rejects a plugin whose api-version is newer than the server. Every
# 1.21.x server accepts the 1.21 API line, so a single 1.21.x artifact loads on
# 1.21.1 through 1.21.11; 26.3 builds declare their own API line.
if [[ -n "${PAPER_PLUGIN_API_VERSION:-}" ]]; then
  plugin_api_version=${PAPER_PLUGIN_API_VERSION}
elif [[ "${paper_api_version}" == 1.21* ]]; then
  plugin_api_version=1.21
else
  plugin_api_version=${paper_api_version}
fi

if [[ -n "${PAPER_API_COORD:-}" ]]; then
  paper_api_coord=${PAPER_API_COORD}
elif [[ "${paper_api_version}" == 1.21* ]]; then
  paper_api_coord=1.21.11-R0.1-SNAPSHOT
else
  paper_api_coord=26.3.build.254-stable
fi

# Nexo's published Maven artifact is API-only and omits its relocated GUI
# library (com.nexomc.libs.gui). Build a provided compile stub that relocates
# triumph-gui into that package so the Nexo catalogue compiles. The stub is
# never bundled; the installed Nexo plugin provides these classes at runtime.
stub_jar="${root_dir}/libs/nexo-gui-api.jar"
if [[ ! -f "${stub_jar}" ]]; then
  triumph_jar="${root_dir}/build-stubs/nexo-gui/triumph-gui-3.2.0-SNAPSHOT.jar"
  if [[ ! -f "${triumph_jar}" ]]; then
    triumph_jar=$(mktemp -u).jar
    base="https://repo.triumphteam.dev/snapshots/dev/triumphteam/triumph-gui/3.2.0-SNAPSHOT"
    ver=$(curl -fsSL "${base}/maven-metadata.xml" | grep -oE '<value>3\.2\.0-[0-9.]+-[0-9]+</value>' | head -1 | sed 's/<[^>]*>//g')
    curl -fsSL "${base}/triumph-gui-${ver}.jar" -o "${triumph_jar}"
  fi
  mkdir -p "$(dirname "${stub_jar}")"
  python3 "${root_dir}/build-stubs/nexo-gui/relocate.py" "${triumph_jar}" "${stub_jar}"
fi

output=${1:-"${root_dir}/dist/HammerCore-1.4.0-${paper_api_version}.jar"}
cd "${root_dir}"
mvn -q clean package \
  -Dpaper.version="${paper_api_version}" \
  -Dpaper.api.version="${paper_api_coord}" \
  -Dpaper.api-version="${plugin_api_version}"

mkdir -p "$(dirname "${output}")"
cp "${root_dir}/target/HammerCore-1.4.0-${paper_api_version}.jar" "${output}"
printf 'Built %s from %s %s for Paper %s (plugin api-version %s).\n' \
  "${output}" "HammerCore" "$(git rev-parse --short HEAD)" "${paper_api_version}" "${plugin_api_version}"
