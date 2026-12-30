package org.glstudio.nexus.utils;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Keys that stand for a player's connection, for limits such as "one account per IP", so a plugin can
 * tell that two accounts come from the same place without storing their IPs.
 *
 * <p>A key is the SHA-256 of the address: IPv4 whole, IPv6 by its first 64 bits, the block one home is
 * given, so changing the rest of the address does not give a new key. There is no key for an address
 * that is not public (loopback, LAN, link-local): that is what a server sees when its proxy does not
 * forward the players' IPs, and every player would then share one key.
 */
public final class AddressKeys {

    private static final String PREFIX = "nexus-address:";

    private AddressKeys() {
    }

    /**
     * Returns the key of a player's connection.
     *
     * @param player the player
     * @return the key, or empty when the address is unknown or not public
     */
    public static Optional<String> of(Player player) {
        return of(player.getAddress());
    }

    /**
     * Returns the key of a socket address.
     *
     * @param address the address, may be {@code null}
     * @return the key, or empty when the address is unknown, unresolved or not public
     */
    public static Optional<String> of(@Nullable InetSocketAddress address) {
        return address == null ? Optional.empty() : of(address.getAddress());
    }

    /**
     * Returns the key of an address.
     *
     * @param address the address, may be {@code null}
     * @return the key, or empty when the address is unknown or not public
     */
    public static Optional<String> of(@Nullable InetAddress address) {
        if (address == null || !isPublic(address)) return Optional.empty();
        byte[] bytes = address.getAddress();
        if (address instanceof Inet6Address) bytes = Arrays.copyOf(bytes, 8);
        String family = address instanceof Inet4Address ? "4:" : "6:";
        return Optional.of(sha256(PREFIX + family + HexFormat.of().formatHex(bytes)));
    }

    /**
     * Checks whether an address belongs to the internet rather than to this machine or a private
     * network: not loopback, wildcard, link-local, site-local (10/8, 172.16/12, 192.168/16), carrier
     * NAT (100.64/10) or an IPv6 unique local address (fc00::/7).
     *
     * @param address the address
     * @return {@code true} for a public address
     */
    public static boolean isPublic(InetAddress address) {
        if (address.isLoopbackAddress() || address.isAnyLocalAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            // 100.64.0.0/10, shared by carriers between their customers' routers.
            return !((bytes[0] & 0xFF) == 100 && (bytes[1] & 0xC0) == 64);
        }
        return (bytes[0] & 0xFE) != 0xFC;
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // Every Java runtime ships SHA-256.
            throw new IllegalStateException(e);
        }
    }
}
