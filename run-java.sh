#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p java-core/out
find java-core/src -name '*.java' > /tmp/campusmuleguard-sources.txt
javac -d java-core/out @/tmp/campusmuleguard-sources.txt
java -cp java-core/out com.campusmuleguard.RiskEngineTest
java -cp java-core/out com.campusmuleguard.Main
