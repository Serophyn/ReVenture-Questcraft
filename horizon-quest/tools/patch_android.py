"""QuestCraft's changes to Horizon (at the commit build.sh pins, with the Vivecraft port applied) for
Meta Quest. build.sh runs it after copying the port in and applying its hooks patch:

    python3 -I patch_android.py HORIZON_DIR

- the workspace has crates/horizon-quest, the library Android's NativeActivity loads;
- the game's arguments and event loop come from that library on Android (`game::ANDROID`): there is
  no command line, and winit's event loop is made with the app the system started;
- no system clipboard (arboard has no Android backend): text copied in the game is pasted in it;
- winit's Android keys have no `key_without_modifiers`;
- an error ends the activity, not the process, so QuestCraft's launcher comes back;
- the port's OpenXR (horizon-vr, made for Windows and SteamVR) starts the loader with the app's Java
  VM and makes the instance for the activity, as OpenXR on Android needs.
Each edit must find its text exactly once, so a Horizon or port update that moved it fails here,
not in the headset.
"""
import sys
from pathlib import Path

horizon = Path(sys.argv[1])
crates = horizon / "crates"


def edit(path, old, new, count=1):
    text = path.read_text()
    found = text.count(old)
    if found != count:
        raise SystemExit(f"{path}: expected {count} of {old[:80]!r}, found {found}")
    path.write_text(text.replace(old, new))


# --- the workspace
edit(horizon / "Cargo.toml", '''    "crates/horizon-client",
''', '''    "crates/horizon-client",
    # QuestCraft: the game on Meta Quest (an Android library), see crates/horizon-quest.
    "crates/horizon-quest",
''')

# --- no system clipboard on Android
input_toml = crates / "horizon-client-input/Cargo.toml"
arboard = 'arboard = { version = "3.6.1", default-features = false, features = ["wayland-data-control"] }\n'
edit(input_toml, arboard, "")
input_toml.write_text(input_toml.read_text() + f'''
# No system clipboard on Android: text copied in the game is pasted in the game (clipboard.rs).
[target.'cfg(not(target_os = "android"))'.dependencies]
{arboard}''')
edit(crates / "horizon-client-input/src/clipboard.rs", '''    fn set(&mut self, text: &str);
}
''', '''    fn set(&mut self, text: &str);
}

/// Android has no clipboard arboard can reach: the game's own copy is the one pasted.
#[cfg(target_os = "android")]
#[allow(dead_code)]
mod arboard {
    pub struct Clipboard;
    pub enum Error {
        ContentNotAvailable,
        Unavailable,
    }
    impl Clipboard {
        pub fn new() -> Result<Self, Error> {
            Err(Error::Unavailable)
        }
        pub fn get_text(&mut self) -> Result<String, Error> {
            Err(Error::ContentNotAvailable)
        }
        pub fn set_text(&mut self, _: String) -> Result<(), Error> {
            Err(Error::Unavailable)
        }
    }
}
''')

# --- winit's Android keys
keybinds = crates / "horizon-client-input/src/keybinds.rs"
edit(keybinds, '''    use winit::platform::modifier_supplement::KeyEventExtModifierSupplement;
''', '''    #[cfg(not(target_os = "android"))]
    use winit::platform::modifier_supplement::KeyEventExtModifierSupplement;
''')
edit(keybinds, '''    match event.key_without_modifiers() {''', '''    // Android's winit has no key without its modifiers: the key as typed.
    #[cfg(target_os = "android")]
    let key = event.logical_key.clone();
    #[cfg(not(target_os = "android"))]
    let key = event.key_without_modifiers();
    match key {''')

edit(keybinds, '''    use winit::platform::scancode::PhysicalKeyExtScancode;
''', '''    #[cfg(not(target_os = "android"))]
    use winit::platform::scancode::PhysicalKeyExtScancode;
''')
edit(keybinds, "        PhysicalKey::Code(_) => physical.to_scancode().unwrap_or(0),", '''        // Android's winit has no scan codes for the keys it names
        #[cfg(target_os = "android")]
        PhysicalKey::Code(_) => 0,
        #[cfg(not(target_os = "android"))]
        PhysicalKey::Code(_) => physical.to_scancode().unwrap_or(0),''')
client = crates / "horizon-client/src"
window_handler = client / "game/runtime/window_handler.rs"
edit(window_handler, '''            use winit::platform::modifier_supplement::KeyEventExtModifierSupplement;
''', '''            #[cfg(not(target_os = "android"))]
            use winit::platform::modifier_supplement::KeyEventExtModifierSupplement;
''')
edit(window_handler, '''                &event.key_without_modifiers(),''', '''                // Android's winit has no key without its modifiers: the key as typed.
                #[cfg(target_os = "android")]
                &event.logical_key,
                #[cfg(not(target_os = "android"))]
                &event.key_without_modifiers(),''')

# --- Horizon's launcher-cache leases ("holder"), which mods' processes share: none on Android
# (horizon-mod-package builds them for Linux, macOS and Windows only), where no mods are bundled
entry = client / "entry.rs"
edit(entry, '''    horizon_mod_package::holder::enter();
''', '''    #[cfg(not(target_os = "android"))]
    horizon_mod_package::holder::enter();
''')
edit(entry, '''    let capture = horizon_mod_package::holder::acquire(&launch);''', '''    #[cfg(not(target_os = "android"))]
    let capture = horizon_mod_package::holder::acquire(&launch);
    #[cfg(target_os = "android")]
    let capture = None;''')
edit(crates / "horizon-game/src/lib.rs", '''    std::hint::black_box(&horizon_mod_package::holder::CAPABILITY);
''', '''    #[cfg(not(target_os = "android"))]
    std::hint::black_box(&horizon_mod_package::holder::CAPABILITY);
''')

# --- the arguments and the event loop from the Android library
edit(client / "game.rs", '''    window::{CursorGrabMode, Window, WindowId},
};
''', '''    window::{CursorGrabMode, Window, WindowId},
};

/// Android (Meta Quest, QuestCraft's horizon-quest): the app the system started and the
/// arguments its entry point passes, as there is no command line.
#[cfg(target_os = "android")]
pub static ANDROID: std::sync::OnceLock<(winit::platform::android::activity::AndroidApp, Vec<String>)> =
    std::sync::OnceLock::new();

/// The program's arguments: the command line's, on Android its entry point's.
pub fn program_args() -> Vec<std::ffi::OsString> {
    #[cfg(target_os = "android")]
    if let Some((_, args)) = ANDROID.get() {
        return args.iter().map(Into::into).collect();
    }
    std::env::args_os().skip(1).collect()
}

/// The event loop: on Android it is made with the app the system started.
pub(crate) fn android_event_loop() -> std::result::Result<EventLoop<()>, EventLoopError> {
    #[cfg(target_os = "android")]
    if let Some((app, _)) = ANDROID.get() {
        use winit::platform::android::EventLoopBuilderExtAndroid;
        return EventLoop::builder().with_android_app(app.clone()).build();
    }
    EventLoop::new()
}
''', 1)
edit(client / "entry.rs", '''        command.args(std::env::args_os().skip(1));''', '''        command.args(game::program_args());''')
edit(client / "entry.rs", '''        std::process::exit(if usage {
            game::exit_code::USAGE
        } else {
            game::exit_code::ERROR
        });
    }
    horizon_hooks::engine::shutdown();''', '''        // On Android the game is a library its activity runs: returning ends the activity, and
        // QuestCraft's launcher comes back (an exit would take the process down first).
        #[cfg(not(target_os = "android"))]
        std::process::exit(if usage {
            game::exit_code::USAGE
        } else {
            game::exit_code::ERROR
        });
        #[cfg(target_os = "android")]
        return;
    }
    horizon_hooks::engine::shutdown();''')
for name in ["no_resources.rs", "resource_loader.rs", "loading_screen.rs"]:
    edit(client / "game/runtime" / name, "EventLoop::new()?", "crate::game::android_event_loop()?")

# --- OpenXR on Android (the port's horizon-vr)
vr = crates / "horizon-vr"
vr_toml = vr / "Cargo.toml"
edit(vr_toml, '''[target.'cfg(windows)'.dependencies]''', '''[target.'cfg(target_os = "android")'.dependencies]
# QuestCraft: the app's Java VM and activity, for the OpenXR loader and instance on a Quest.
ndk-context = "0.1"

[target.'cfg(windows)'.dependencies]''')
vr_lib = vr / "src/lib.rs"
edit(vr_lib, '''    let entry = unsafe { xr::Entry::load(&()) }''', '''    // On Android (QuestCraft, a Quest) the loader starts with the app's Java VM and activity.
    #[cfg(target_os = "android")]
    let platform = {
        let context = ndk_context::android_context();
        // Safety: the JavaVM and the activity of this process, as ndk-context keeps them.
        unsafe { xr::AndroidPlatformInfo::new(context.vm(), context.context()) }
    };
    #[cfg(not(target_os = "android"))]
    let platform = ();
    let entry = unsafe { xr::Entry::load(&platform) }''')
edit(vr_lib, '''    enabled.khr_vulkan_enable = true;
    body_tracking::enable_extensions''', '''    enabled.khr_vulkan_enable = true;
    #[cfg(target_os = "android")]
    {
        enabled.khr_android_create_instance = true;
    }
    body_tracking::enable_extensions''')
edit(vr_lib, '''            &enabled,
            &[],
            &(),
        )
        .map_err(|e| format!("OpenXR instance (is SteamVR running?): {e}"))?;''', '''            &enabled,
            &[],
            &platform,
        )
        .map_err(|e| format!("OpenXR instance (is SteamVR running?): {e}"))?;''')
# --- the eyes' size on a Quest: Horizon draws the whole world for each eye, and at the runtime's
# recommended size (1680x1760 on a Quest 3) that is too much for its GPU. QuestCraft's VR activity
# sets HORIZON_XR_SCALE (0.75); Visor mode keeps its own setting.
edit(crates / "horizon-client/src/game/vr/vr_settings.rs",
     "    horizon_vr::set_render_scale(if s.visor { s.render_scale } else { 1.0 });",
     '''    let device_scale = std::env::var("HORIZON_XR_SCALE")
        .ok()
        .and_then(|v| v.parse::<f32>().ok())
        .unwrap_or(1.0);
    horizon_vr::set_render_scale(if s.visor { s.render_scale } else { device_scale });''')
print("patched", horizon)
