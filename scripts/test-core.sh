#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
compiler=(javac)
if ! command -v javac >/dev/null; then compiler=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
"${compiler[@]}" -d "$tmp" "$root"/app/src/main/java/com/shreeji/yourdrive/core/{Policy,TaskBudget,PhoneCommand}.java "$root"/scripts/CoreSmoke.java
java -cp "$tmp" CoreSmoke
