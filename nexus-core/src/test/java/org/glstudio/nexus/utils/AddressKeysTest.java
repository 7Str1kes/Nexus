package org.glstudio.nexus.utils;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AddressKeysTest {

    private static InetAddress ip(String text) throws UnknownHostException {
        return InetAddress.getByName(text);
    }

    @Test
    void sameAddressSameKey() throws UnknownHostException {
        String key = AddressKeys.of(ip("81.32.10.5")).orElseThrow();
        assertEquals(key, AddressKeys.of(new InetSocketAddress(ip("81.32.10.5"), 51234)).orElseThrow());
        assertNotEquals(key, AddressKeys.of(ip("81.32.10.6")).orElseThrow());
        assertTrue(key.matches("[0-9a-f]{64}"), key);
    }

    @Test
    void ipv6SharesTheKeyOfItsBlock() throws UnknownHostException {
        String key = AddressKeys.of(ip("2a01:4f8:1c0c:8a3e::1")).orElseThrow();
        assertEquals(key, AddressKeys.of(ip("2a01:4f8:1c0c:8a3e:abcd:1234:5678:9")).orElseThrow());
        assertNotEquals(key, AddressKeys.of(ip("2a01:4f8:1c0c:8a3f::1")).orElseThrow());
    }

    @Test
    void ipv4MappedIsTheSameAsIpv4() throws UnknownHostException {
        assertEquals(AddressKeys.of(ip("81.32.10.5")), AddressKeys.of(ip("::ffff:81.32.10.5")));
    }

    @Test
    void noKeyForAddressesThatAreNotPublic() throws UnknownHostException {
        for (String address : new String[]{"127.0.0.1", "0.0.0.0", "10.1.2.3", "172.20.0.4", "192.168.1.10",
                "169.254.3.3", "100.70.1.1", "::1", "fe80::1", "fd12:3456::1"}) {
            assertTrue(AddressKeys.of(ip(address)).isEmpty(), address);
        }
        assertTrue(AddressKeys.of((InetSocketAddress) null).isEmpty());
        assertTrue(AddressKeys.of(InetSocketAddress.createUnresolved("example.org", 25565)).isEmpty());
    }
}
