package com.wupeng.wskinloader.client.skin;

import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

/** Fake-IP ranges for HTTPS texture downloads through the system's existing routes. */
final class FakeIpRanges {
    static final String PROPERTY = "wskinloader.fakeIpRanges";
    static final FakeIpRanges CONFIGURED = new FakeIpRanges(System.getProperty(PROPERTY, ""));

    private final List<Cidr> ranges;

    FakeIpRanges(String additionalRanges) {
        var configured = new ArrayList<>(List.of(Cidr.parse("198.18.0.0/15"), Cidr.parse("2001:2::/48")));
        for (String raw : additionalRanges.split(",")) {
            String value = raw.strip();
            if (value.isEmpty()) continue;
            try {
                configured.add(Cidr.parse(value));
            } catch (IllegalArgumentException e) {
                LoggerFactory.getLogger(FakeIpRanges.class).warn("Ignoring invalid {} range: {}", PROPERTY, value);
            }
        }
        ranges = List.copyOf(configured);
    }

    boolean contains(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isMulticastAddress()) return false;
        byte[] bytes = address.getAddress();
        int first = Byte.toUnsignedInt(bytes[0]);
        if (bytes.length == 4) {
            if (first == 0 || first == 255) return false;
        } else if ((first & 0xE0) != 0x20 && (first & 0xFE) != 0xFC) {
            // Permit global unicast and ULA, excluding IPv4-compatible and NAT64 destinations.
            return false;
        }
        return ranges.stream().anyMatch(range -> range.contains(bytes));
    }

    private record Cidr(byte[] network, int prefix) {
        static Cidr parse(String value) {
            int slash = value.indexOf('/');
            if (slash < 1) throw new IllegalArgumentException("Expected an address and prefix length");
            String literal = value.substring(0, slash);
            byte[] network = InetAddress.ofLiteral(literal).getAddress();
            int prefix = Integer.parseInt(value.substring(slash + 1));
            if (prefix < 1 || prefix > network.length * Byte.SIZE || literal.indexOf('%') >= 0
                    || (literal.indexOf(':') >= 0 && network.length == 4)) {
                throw new IllegalArgumentException("Invalid prefix or address family");
            }
            return new Cidr(network, prefix);
        }

        boolean contains(byte[] address) {
            if (address.length != network.length) return false;
            int fullBytes = prefix / Byte.SIZE;
            for (int i = 0; i < fullBytes; i++) {
                if (address[i] != network[i]) return false;
            }
            int remainingBits = prefix % Byte.SIZE;
            if (remainingBits == 0) return true;
            int mask = 0xFF & (0xFF << (Byte.SIZE - remainingBits));
            return (address[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }
}
