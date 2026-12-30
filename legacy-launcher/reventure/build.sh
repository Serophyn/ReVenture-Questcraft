#!/bin/bash
# Rebuilds reventure/xr.jar inside the legacy launcher's jar (ReVenture's VR on the Quest). The stub VRRuntime is only
# compiled against; the game has the real one. Needs a JDK 11 or newer.
set -e
cd "$(dirname "$0")"
JAR=../../pojlib/src/main/assets/legacy/questcraft-legacy-launcher.jar
LWJGL=../../pojlib/src/main/assets/lwjgl/lwjgl-glfw-classes.jar
rm -rf work && mkdir -p work/stubs work/classes work/res/reventure
javac --release 8 -nowarn -d work/stubs stubs/net/minecraft/client/vr/VRRuntime.java
javac --release 8 -nowarn -d work/classes -cp "work/stubs:$JAR:$LWJGL" src/questcraft/reventure/QuestRuntime.java
jar --create --file work/res/reventure/xr.jar -C work/classes .
jar --update --file "$JAR" -C work/res reventure/xr.jar
