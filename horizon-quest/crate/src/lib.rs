//! Horizon on Meta Quest (QuestCraft): the game, started by Android's NativeActivity.
//!
//! Horizon's own game (horizon-game's main, as the desktop executable starts it) runs unchanged
//! but for its arguments and event loop, which on Android come from this entry point
//! (`horizon_client::game::ANDROID`, from tools/patch_android.py). In VR it is the Vivecraft port's
//! (vivecraft-port/), which Horizon starts when `HORIZON_VR` is set.
#![cfg(target_os = "android")]

use std::path::Path;
use winit::platform::android::activity::AndroidApp;

/// The prepared resources' version (research-lock.json's).
const VERSION: &str = "26.3";

/// The game's arguments from QuestCraft's launcher, one per line, in the app's internal files
/// (HorizonActivity writes it before the library starts): the instance's game folder, the
/// prepared resources and the player's name.
const LAUNCH_ARGS: &str = "horizon-args.txt";

#[unsafe(no_mangle)]
fn android_main(app: AndroidApp) {
    let args = app
        .internal_data_path()
        .and_then(|files| std::fs::read_to_string(files.join(LAUNCH_ARGS)).ok())
        .map(|text| text.lines().map(str::to_owned).filter(|a| !a.is_empty()).collect())
        .unwrap_or_else(|| standalone_args(&app));
    let (args, vr) = without_flag(args, "--vr");
    let _ = horizon_client::game::ANDROID.set((app, args));
    // VR: the Vivecraft port's OpenXR, which the renderer opens its device through. Without it the
    // game is on the window (a panel on the Quest).
    if vr {
        // Safety: before the game starts any thread that reads the environment.
        unsafe { std::env::set_var("HORIZON_VR", "1") };
    }
    // Logging, the crash handler, the mods' host and the game, as the desktop executable starts them
    horizon_game::main();
}

/// Started on its own (Horizon-quest.apk): the app's folder on shared storage
/// (Android/data/<package>/files), where the resources and the game folder can be reached over
/// USB; the internal one when there is none.
/// `args` without `flag` (one Horizon does not take), and whether it was there.
fn without_flag(mut args: Vec<String>, flag: &str) -> (Vec<String>, bool) {
    let before = args.len();
    args.retain(|a| a != flag);
    let found = args.len() != before;
    (args, found)
}

fn standalone_args(app: &AndroidApp) -> Vec<String> {
    let Some(base) = app.external_data_path().or_else(|| app.internal_data_path()) else {
        return Vec::new();
    };
    let path = |p: &Path| p.display().to_string();
    vec![
        "--game-dir".to_owned(),
        path(&base.join("horizon")),
        "--home".to_owned(),
        path(&base.join("horizon")),
        "--resources".to_owned(),
        path(&base.join("resources").join(VERSION)),
    ]
}
