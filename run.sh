#!/usr/bin/env bash
# 一键启动：构建（如需要）并运行改枪系统
set -e
cd "$(dirname "$0")"

if [ ! -f target/arsenal-lab.jar ]; then
  echo "[arsenal-lab] 首次运行，正在构建..."
  mvn -q -DskipTests package
fi

exec java -jar target/arsenal-lab.jar "$@"
