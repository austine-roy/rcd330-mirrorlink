package dev.mirrorlink.lab;

/** Gate discovery on the supported MirrorLink USB address, not any private subnet. */
public final class CarNetworkPolicy {
    private CarNetworkPolicy() {}
    public static boolean accepts(String address, int prefix) {
        return "192.168.7.2".equals(address) && prefix == 24;
    }
}
