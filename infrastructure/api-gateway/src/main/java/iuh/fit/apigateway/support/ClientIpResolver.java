package iuh.fit.apigateway.support;

import io.netty.util.NetUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** Single-hop Caddy ingress. Never trust a forwarding header from an unlisted peer. */
@Component
public class ClientIpResolver {
    private final Set<InetAddress> trustedProxies;

    public ClientIpResolver(@Value("${app.proxy.trusted-ips:}") String trustedIps) {
        trustedProxies = Arrays.stream(trustedIps.split(","))
                .map(String::trim).filter(value -> !value.isEmpty())
                .map(value -> {
                    InetAddress address = parseLiteral(value);
                    if (address == null) {
                        throw new IllegalArgumentException("app.proxy.trusted-ips must contain IP literals only");
                    }
                    return address;
                }).collect(Collectors.toUnmodifiableSet());
    }

    public String resolve(ServerHttpRequest request) {
        var socket = request.getRemoteAddress();
        if (socket == null || socket.getAddress() == null) return null;
        InetAddress peer = socket.getAddress();
        if (trustedProxies.contains(peer)) {
            var values = request.getHeaders().get("X-Real-IP");
            // Caddy overwrites this header with one literal. Reject lists and duplicate headers.
            if (values != null && values.size() == 1) {
                InetAddress forwarded = parseLiteral(values.getFirst());
                if (forwarded != null && !forwarded.isAnyLocalAddress() && !forwarded.isMulticastAddress()) {
                    return forwarded.getHostAddress();
                }
            }
        }
        // No X-Forwarded-For fallback: only the explicit Caddy header is part of this contract.
        return peer.getHostAddress();
    }

    private static InetAddress parseLiteral(String value) {
        if (value == null) return null;
        String literal = value.trim();
        if (literal.contains("%") || literal.startsWith("[")
                || (!NetUtil.isValidIpV4Address(literal) && !NetUtil.isValidIpV6Address(literal))) return null;
        try {
            // Validated above, so this cannot perform a hostname lookup.
            return InetAddress.getByName(literal);
        } catch (UnknownHostException exception) {
            return null;
        }
    }
}
