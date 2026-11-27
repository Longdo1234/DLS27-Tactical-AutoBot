#!/usr/bin/env bash
# Xếp các file để phẳng vào đúng cấu trúc thư mục của Gradle (chạy tự động trong GitHub Actions).
set -e
shopt -s nullglob
J=app/src/main/java/com/example/dlsbot
mkdir -p "$J" app/src/main/res/xml app/src/main/res/values
for f in *.kt; do mv "$f" "$J/"; done
[ -f AndroidManifest.xml ]       && mv AndroidManifest.xml app/src/main/
[ -f accessibility_config.xml ]  && mv accessibility_config.xml app/src/main/res/xml/
[ -f strings.xml ]               && mv strings.xml app/src/main/res/values/
[ -f app.build.gradle.kts ]      && mv app.build.gradle.kts app/build.gradle.kts
echo "Đã xếp file xong:"; find app -type f | sort
