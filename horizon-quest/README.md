# Horizon on Meta Quest

[Horizon](https://github.com/horizon-rust/horizon) (MIT) is Minecraft Java Edition 26.3's client and game logic
rewritten in Rust, checked against the real game, with no Mojang code or files in it: it prepares its resources
from your own copy of 26.3. This folder builds it for Meta Quest, as QuestCraft's launcher runs it (the loader
**Horizon**), and is where its VR goes.

`build.sh` fetches Horizon at a pinned commit into `work/horizon`, adds the Vivecraft port (`vivecraft-port/`),
runs `tools/patch_android.py`, applies `patches/`, adds `crate/` as `crates/horizon-quest`, and makes
`dist/horizon-android.zip`, which godot-launcher/build-apk.sh puts in the launcher's APK. On a fresh machine
`tools/setup-build-env.sh` installs what it needs (Android SDK and NDKs, Godot 4.4.1, Rust 1.100, cargo-ndk, JDKs 17
and 25); then `source /home/user/qc-tools/env.sh`.

- `arm64-v8a/libhorizon_quest.so`: the game, the library HorizonActivity (a NativeActivity) loads. `crate/` is its
  `android_main`: it reads the arguments the launcher wrote (`horizon-args.txt`: the instance's folder, the prepared
  resources, the player's name) and starts Horizon's own game (horizon-game's `main`), with `HORIZON_VR=1` when the
  launcher asks for VR (`--vr`).
- `arm64-v8a/libhorizon_prepare.so`: horizon-prepare, which prepares the resources on the headset (a program, named
  lib*.so so that Android installs it where programs may be started).
- `arm64-v8a/libhqjava.so`: `java` for it (`javalauncher/`). The Java 25 runtime the app downloads can't start its own
  bin/java; this loads its `lib/libjli.so` and hands it the command line, as bin/java does.
- `root.zip`: Horizon's release files the preparer reads, as Horizon's release folder has them: research-lock.json,
  the exporters' sources, the preparer's sources, and the exporters compiled (`exporters/`: Horizon's own classes,
  compiled against 26.3 as Horizon's releases are; the first build needs a JDK 25 in `JAVA25_HOME` and downloads 26.3
  from Mojang for that, `tools/fetch_minecraft.py`).

The changes to Horizon:

- `tools/patch_android.py`: Horizon's game takes its arguments and event loop from the Android entry point (there is
  no command line) and returns instead of exiting after an error (the activity then ends and the launcher comes
  back); Android, which has no clipboard arboard reaches, pastes what was copied in the game; keys are named as typed
  there (winit has no key without modifiers and no scan codes on Android); the launcher-cache "holder" (Linux, macOS
  and Windows only) is left out; and the Vivecraft port's OpenXR starts the Android way (the loader with the app's Java
  VM, the instance for the activity), its eyes at the size the VR activity asks (`HORIZON_XR_SCALE`, 0.75).
- `patches/0002-prepare-java-launcher.patch`: horizon-prepare starts Java through the program `HORIZON_JAVA` names.

**VR** is v1nx0's Vivecraft for Horizon (<https://github.com/v1nx0/horizon-vivecraft-vr>, **LGPL-3.0**), vendored
unchanged in `vivecraft-port/` (its README says what each part is): OpenXR sharing the game's Vulkan device, both eyes
drawn from the headset, menus on a panel with a laser, roomscale, arms and held items at the controllers, aiming,
mining and hitting with the controllers, climbing, bow, teleport, the radial menu, the wrist HUD and VR Settings. It
was made for Windows and SteamVR, so on the Quest it is new; its own status is `vivecraft-port/VR_PORT_STATUS.md`.
QuestCraft's first OpenXR core (MIT, the menus' panel and laser, aim, roomscale and snap turning) came before it and is
in this folder's history; `vr-desktop-test.png` and `vr-menu-test.png` are from it.
