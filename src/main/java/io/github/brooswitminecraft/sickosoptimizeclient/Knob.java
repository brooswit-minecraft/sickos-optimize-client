package io.github.brooswitminecraft.sickosoptimizeclient;

/** One isolated setting. Values are canonical local strings, never arbitrary config keys. */
interface Knob {
    String id();
    String get();
    String next(String value, TrialPolicy.Direction direction);
    boolean set(String value);
    default boolean restore(String before) { return set(before); }
    default boolean persisted() { return true; }
    default boolean available() { return true; }
    default boolean manuallyChanged() { return false; }
    default void release() {}
    default boolean sampleReady() { return true; }
    default int settleSeconds() { return 6; }
}
