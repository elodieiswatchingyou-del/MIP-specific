package com.enigma.mipspecific.client;

/**
 * Shared client-active flag. Kept free of client-only Minecraft types so the
 * class can safely be referenced by the common network registration code.
 */
public final class PossessionClientState {
    private static volatile boolean active;

    private PossessionClientState() {}

    public static boolean isActive() {
        return active;
    }

    public static void setActive(boolean value) {
        active = value;
    }
}
