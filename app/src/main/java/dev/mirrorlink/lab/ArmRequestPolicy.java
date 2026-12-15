package dev.mirrorlink.lab;

/** One-shot, short-lived CLI request; restored activity intents cannot re-arm. */
public final class ArmRequestPolicy {
    private ArmRequestPolicy() {}
    public static boolean accept(boolean restored, long now, long created, String token, String consumed) {
        return !restored && created > 0 && now >= created && now - created <= 30000
            && token != null && token.matches("[a-f0-9-]{36}") && !token.equals(consumed);
    }
}
