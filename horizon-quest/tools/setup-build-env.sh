#!/usr/bin/env bash
# Installs what building QuestCraft's Horizon (horizon-quest/build.sh) and the launcher APK
# (godot-launcher/build-apk.sh) needs, on a fresh Linux x86-64 machine, into $TOOLS
# (default /home/user/qc-tools), and prints the variables the two scripts read:
#
#   bash horizon-quest/tools/setup-build-env.sh && source /home/user/qc-tools/env.sh
#
# - the Android SDK: cmdline-tools, platform-tools, platform 34, build-tools 34.0.0, NDK r27c
#   (cargo-ndk's) and r23c (the Godot template's Gradle build strips native libraries with it)
# - Godot 4.4.1 (headless editor) and its export templates
# - Rust 1.100.0 with the aarch64-linux-android target, and cargo-ndk
# - JDK 17 (Gradle, Godot's export) and JDK 25 (Horizon's resource exporters, horizon-prepare)
# Each step is skipped when its result is already there.
set -euo pipefail

TOOLS="${TOOLS:-/home/user/qc-tools}"
mkdir -p "$TOOLS"
cd "$TOOLS"
fetch() { curl -fsSL --retry 4 --retry-delay 3 -o "$2" "$1"; }

# --- Android SDK
SDK="$TOOLS/android-sdk"
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  fetch https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip cmdline-tools.zip
  mkdir -p "$SDK/cmdline-tools"
  rm -rf "$SDK/cmdline-tools/latest" "$SDK/cmdline-tools/cmdline-tools"
  unzip -q cmdline-tools.zip -d "$SDK/cmdline-tools"
  mv "$SDK/cmdline-tools/cmdline-tools" "$SDK/cmdline-tools/latest"
  rm cmdline-tools.zip
fi

# --- JDKs (17 runs sdkmanager and Gradle)
JDK17="$TOOLS/jdk17"
JDK25="$TOOLS/jdk25"
jdk() { # version, directory
  [ -x "$2/bin/java" ] && return
  fetch "https://api.adoptium.net/v3/binary/latest/$1/ga/linux/x64/jdk/hotspot/normal/eclipse" "jdk$1.tar.gz"
  mkdir -p "$2"
  tar -xzf "jdk$1.tar.gz" -C "$2" --strip-components=1
  rm "jdk$1.tar.gz"
}
jdk 17 "$JDK17"
jdk 25 "$JDK25"

if [ ! -d "$SDK/ndk/27.2.12479018" ] || [ ! -d "$SDK/build-tools/34.0.0" ]; then
  yes | JAVA_HOME="$JDK17" "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --licenses >/dev/null || true
  JAVA_HOME="$JDK17" "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" \
    "platform-tools" "platforms;android-34" "build-tools;34.0.0" "ndk;27.2.12479018" "ndk;23.2.8568313" >/dev/null
fi

# --- Godot 4.4.1 and its export templates
GODOT="$TOOLS/godot/godot"
if [ ! -x "$GODOT" ]; then
  fetch https://github.com/godotengine/godot/releases/download/4.4.1-stable/Godot_v4.4.1-stable_linux.x86_64.zip godot.zip
  mkdir -p "$TOOLS/godot"
  unzip -q godot.zip -d "$TOOLS/godot"
  mv "$TOOLS/godot/Godot_v4.4.1-stable_linux.x86_64" "$GODOT"
  rm godot.zip
fi
templates="$HOME/.local/share/godot/export_templates/4.4.1.stable"
if [ ! -f "$templates/android_source.zip" ]; then
  fetch https://github.com/godotengine/godot/releases/download/4.4.1-stable/Godot_v4.4.1-stable_export_templates.tpz templates.tpz
  mkdir -p "$templates"
  # only what an Android export uses
  unzip -q -j templates.tpz 'templates/android_*' 'templates/version.txt' -d "$templates"
  rm templates.tpz
fi

# --- Gradle: Maven Central through Google's mirror of it first (Central answers busy build machines
# with 429 Too Many Requests)
mkdir -p "$HOME/.gradle/init.d"
cat > "$HOME/.gradle/init.d/central-mirror.gradle" <<'EOF'
def mirror = 'https://maven-central.storage-download.googleapis.com/maven2/'
beforeSettings { settings ->
    settings.pluginManagement.repositories.maven { url mirror }
    // builds that take every dependency from the settings' repositories (Pojlib's)
    settings.dependencyResolutionManagement.repositories.maven { url mirror }
}
allprojects {
    buildscript.repositories.maven { url mirror }
    repositories.maven { url mirror }
}
EOF

# --- Rust
rustup toolchain install 1.100.0 --profile minimal --target aarch64-linux-android >/dev/null
command -v cargo-ndk >/dev/null || cargo install cargo-ndk --locked >/dev/null

cat > "$TOOLS/env.sh" <<EOF
export ANDROID_HOME="$SDK" ANDROID_SDK_ROOT="$SDK"
export JAVA_HOME="$JDK17" JAVA25_HOME="$JDK25"
export GODOT="$GODOT"
export PATH="\$HOME/.cargo/bin:\$PATH"
EOF
echo "ready: source $TOOLS/env.sh"
