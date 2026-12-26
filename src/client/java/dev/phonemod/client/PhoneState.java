package dev.phonemod.client;

/** How far the phone is pulled out: 0 = pocketed, 1 = fully raised. */
public final class PhoneState {
    private static float progress;
    private PhoneState() {}
    public static float progress() { return progress; }
    public static void set(float value) { progress = Math.max(0f, Math.min(1f, value)); }
    public static void reset() { progress = 0f; }
}
