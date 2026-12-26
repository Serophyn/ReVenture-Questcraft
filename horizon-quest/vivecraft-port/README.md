# Vivecraft for Horizon (vendored)

The VR mode QuestCraft's Horizon runs in the headset: **Horizon VR**, v1nx0's port of Vivecraft to
the Horizon client, from <https://github.com/v1nx0/horizon-vivecraft-vr> at commit
`25458e32363f75835d7aa1415eeea555950f916e` (2026-12-18, v0.5.0). It is licensed under the
**GNU LGPL 3.0** (`LICENSE.md`, with Vivecraft's own notices); every ported file names the Vivecraft
file it comes from. Kept here unchanged so a build does not depend on that repository staying up:

| Here | There | What |
|---|---|---|
| `horizon-vr/` | `crates/horizon-vr` | OpenXR: the session, the eyes, the controllers, the menu panel and overlays |
| `game-vr/` | `horizon-client-vr/vr` | the game's side (`crates/horizon-client/src/game/vr`): Vivecraft's trackers, roomscale, arms and items, teleport, radial menu, VR settings... |
| `horizon-hooks.patch` | `horizon-hooks.patch` | the changes to Horizon (made against Horizon `6d765e0`) that call them |
| `VR_PORT_STATUS.md` | `VR_PORT_STATUS.md` | what is ported, and how it is meant to be used |

`horizon-quest/build.sh` copies these into Horizon at `6d765e0` and applies the patch; then
`tools/patch_android.py` makes what the port did for Windows and SteamVR work on the Quest
(the OpenXR loader started with the app's Java VM, the instance made for the activity) and gives
Horizon an Android entry point. The QuestCraft changes are kept in that script, not here, so this
folder can be replaced by a newer copy of the port as it is.
