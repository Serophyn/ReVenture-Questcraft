package questcraft.reventure;

import java.io.File;

import net.minecraft.client.vr.VRRuntime;
import questcraft.legacy.vr.VRFrame;
import questcraft.legacy.vr.VRMath;
import questcraft.legacy.vr.VRSessionXR;

/**
 * ReVenture's headset on the Quest: its VRRuntime on the launcher's OpenXR session. Loaded by the game's class loader
 * (from the launcher's reventure/xr.jar), as the interface is the game's.
 */
public final class QuestRuntime implements VRRuntime, VRRuntime.Resizable {
    /** ReVenture tilts a non-wand controller's pose down by this much, as SteamVR's Touch pose points up */
    private static final float TILT = 40.0f;

    private VRSessionXR session;
    private float startScale = 0.6f;
    private final VRFrame frame = new VRFrame();
    private int left, right;

    public void start(File gameDir) throws Exception {
        // the swapchains are made at the headset's full size, and the game draws the part its slider chooses
        try {
            startScale = Float.parseFloat(System.getProperty("questcraft.legacy.vr.scale", "0.6"));
        } catch (NumberFormatException ignored) {
        }
        System.setProperty("questcraft.legacy.vr.scale", "1.0");
        session = new VRSessionXR();
        if (!session.start()) {
            System.setProperty("questcraft.legacy.gamevr.state", "failed");
            throw new IllegalStateException("OpenXR could not start, see above");
        }
        // the game asks where the eyes are before its first frame: a few empty frames until the headset knows
        long until = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < until) {
            if (session.beginFrame(frame)) {
                session.endFrame(frame, 0, 0);
                if (frame.headTracked) break;
            } else {
                Thread.sleep(10);
            }
        }
    }

    public float defaultScale() {
        return startScale;
    }

    public float maxScale() {
        return 1.0f;
    }

    public void setEyeSize(int width, int height) {
        session.setRenderSize(width, height);
    }

    public int width() {
        return session.eyeWidth();
    }

    public int height() {
        return session.eyeHeight();
    }

    public void setEyeTextures(int left, int right) {
        this.left = left;
        this.right = right;
        System.setProperty("questcraft.legacy.gamevr.state", "active");
    }

    public float[] eyeToHead(int eye) {
        float[] head = pose(frame.headPosition, frame.headOrientation);
        float dx = frame.eyePosition[eye][0] - frame.headPosition[0];
        float dy = frame.eyePosition[eye][1] - frame.headPosition[1];
        float dz = frame.eyePosition[eye][2] - frame.headPosition[2];
        // the offset along the head's own right, up and back
        float x = dx * head[0] + dy * head[4] + dz * head[8];
        float y = dx * head[1] + dy * head[5] + dz * head[9];
        float z = dx * head[2] + dy * head[6] + dz * head[10];
        if (Math.abs(x) < 0.01f || Math.abs(x) > 0.1f) {
            x = eye == 0 ? -0.032f : 0.032f;   // not located yet
            y = z = 0;
        }
        return new float[]{1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z};
    }

    public float[] projection(int eye, float near, float far) {
        float[] fov = frame.eyeFov[eye];
        float l = (float) Math.tan(fov[0]), r = (float) Math.tan(fov[1]);
        float u = (float) Math.tan(fov[2]), d = (float) Math.tan(fov[3]);
        return new float[]{
                2 / (r - l), 0, (r + l) / (r - l), 0,
                0, 2 / (u - d), (u + d) / (u - d), 0,
                0, 0, -(far + near) / (far - near), -2 * far * near / (far - near),
                0, 0, -1, 0};
    }

    public float[] waitPoses() {
        session.endFrame(frame, 0, 0);   // one left open by a frame that was never submitted
        if (!session.beginFrame(frame)) {
            try {
                Thread.sleep(10);   // the headset is off or asleep: no spinning
            } catch (InterruptedException ignored) {
            }
            return null;
        }
        return frame.headTracked ? pose(frame.headPosition, frame.headOrientation) : null;
    }

    public Controller controller(int hand) {
        if (!frame.handTracked[hand]) return null;
        Controller controller = new Controller();
        // held where the grip is, pointing where the aim does, tilted up by what the game tilts back down
        float[] m = pose(frame.gripPosition[hand], frame.aimOrientation[hand]);
        float cos = (float) Math.cos(Math.toRadians(TILT)), sin = (float) Math.sin(Math.toRadians(TILT));
        for (int row = 0; row < 3; row++) {
            float up = m[row * 4 + 1], back = m[row * 4 + 2];
            m[row * 4 + 1] = up * cos + back * sin;
            m[row * 4 + 2] = -up * sin + back * cos;
        }
        controller.pose = m;

        boolean isLeft = hand == 0;
        boolean upper = isLeft ? frame.y || frame.menu : frame.b;
        boolean lower = isLeft ? frame.x : frame.a;
        boolean stickClick = isLeft ? frame.leftStickClick : frame.rightStickClick;
        float grip = isLeft ? frame.leftGrip : frame.rightGrip;
        controller.trigger = isLeft ? frame.leftTrigger : frame.rightTrigger;
        controller.stickX = isLeft ? frame.leftX : frame.rightX;
        controller.stickY = isLeft ? frame.leftY : frame.rightY;
        long pressed = 0;
        if (upper) pressed |= 1L << 1;
        if (grip > 0.5f) pressed |= 1L << 2;
        if (lower) pressed |= 1L << 7;
        if (stickClick) pressed |= 1L << 32;
        if (controller.trigger > 0.5f) pressed |= 1L << 33;
        controller.pressed = pressed;
        controller.touched = pressed;
        return controller;
    }

    public boolean isWand(int hand) {
        return false;
    }

    public void haptic(int hand, int microseconds) {
        // SteamVR's pulses are under 4 ms, too short to feel here: a much longer one, never faint
        long millis = 40 + Math.min(3000, microseconds) / 40;
        session.haptic(hand, millis * 1_000_000L, 0.4f + 0.6f * Math.min(1.0f, microseconds / 2500.0f));
    }

    public void submit() {
        session.endFrame(frame, left, right);
    }

    /** A 3x4 matrix in rows: right, up, back and position. */
    private static float[] pose(float[] position, float[] q) {
        float[] r = VRMath.quatToMatrix(q[0], q[1], q[2], q[3]);
        return new float[]{r[0], r[1], r[2], position[0], r[3], r[4], r[5], position[1], r[6], r[7], r[8], position[2]};
    }
}
