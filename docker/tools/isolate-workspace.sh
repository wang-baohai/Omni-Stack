#!/bin/sh
# 将只读源码复制到 Docker 管理的可写目录后执行验证命令。
set -eu

SOURCE_DIR="${OMNI_SOURCE_DIR:-/source}"
BUILD_ROOT="${OMNI_BUILD_ROOT:-/build/workspace}"
SUBDIR="${OMNI_SOURCE_SUBDIR:?OMNI_SOURCE_SUBDIR is required}"
SOURCE_PATHS="${OMNI_SOURCE_PATHS:-$SUBDIR}"

if [ ! -d "$SOURCE_DIR/$SUBDIR" ]; then
  echo "isolate-workspace: source directory not found: $SOURCE_DIR/$SUBDIR" >&2
  exit 2
fi

for path in $SOURCE_PATHS; do
  top="${path%%/*}"
  mkdir -p "$BUILD_ROOT/$top"
  find "$BUILD_ROOT/$top" -mindepth 1 -maxdepth 1 ! -name node_modules -exec rm -rf {} +
done

cd "$SOURCE_DIR"
tar -cf - \
  --exclude='*/target' \
  --exclude='*/node_modules' \
  --exclude='*/dist' \
  --exclude='*/.env' \
  --exclude='*.log' \
  $SOURCE_PATHS | tar -xf - -C "$BUILD_ROOT"

if [ -f "$BUILD_ROOT/$SUBDIR/mvnw" ]; then
  sed -i 's/\r$//' "$BUILD_ROOT/$SUBDIR/mvnw"
  chmod +x "$BUILD_ROOT/$SUBDIR/mvnw"
fi

cd "$BUILD_ROOT/$SUBDIR"
exec "$@"
