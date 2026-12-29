package io.github.brooswitminecraft.sickosoptimizeclient;

/** One isolated setting. Values are canonical local strings, never arbitrary config keys. */
interface Knob {
    String id();
    String get();
    String next(String value, TrialPolicy.Direction direction);
    boolean set(String value);
    default boolean restore(String before) { return set(before); }
    /** Finalize only a confirmed A/B/A result. Temporary trial values remain reversible. */
    default boolean commitAccepted() { return true; }
    /** Returns true only when a session-only accepted override must remain owned while paused. */
    default boolean freezeAccepted() { return false; }
    /** Refresh an adapter's bound when a paused session lease is resumed. */
    default void updateLimit(double max) {}
    default boolean persisted() { return true; }
    default boolean available() { return true; }
    default boolean manuallyChanged() { return false; }
    default void release() {}
    default boolean sampleReady() { return true; }
    default int settleSeconds() { return 6; }
}
