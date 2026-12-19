#!/bin/bash
# 유튜브영상번역 — 로컬 빌드 도우미 (검증용, 저장소에 포함하지 않아도 된다)
set -o pipefail
cd /workspace/work/balni-yt-translate || exit 1
export JAVA_HOME=/workspace/toolchain/jdk17
export PATH=/workspace/toolchain/jdk17/bin:$PATH
export ANDROID_HOME=/workspace/toolchain/sdk
export ANDROID_SDK_ROOT=/workspace/toolchain/sdk
export GRADLE_USER_HOME=/workspace/toolchain/gradle-home
export TMPDIR=/workspace/tmp
mkdir -p /workspace/tmp
echo "sdk.dir=/workspace/toolchain/sdk" > local.properties
/workspace/toolchain/gradle-8.11.1/bin/gradle --no-daemon --console=plain \
  -Dorg.gradle.jvmargs="-Xmx1400m -XX:MaxMetaspaceSize=420m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  -Dorg.gradle.workers.max=2 \
  -Pandroid.suppressUnsupportedCompileSdk=36 \
  "$@" 2>&1 | tail -80
exit ${PIPESTATUS[0]}
