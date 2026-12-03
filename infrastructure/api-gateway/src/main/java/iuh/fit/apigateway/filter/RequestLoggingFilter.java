package iuh.fit.apigateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

/** Logs routed requests without URLs, queries, bodies or credentials. */
@Component
public class RequestLoggingFilter implements GlobalFilter, Ordered {
    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return Mono.defer(() -> {
            long started = System.nanoTime();
            Route route = exchange.getAttribute(GATEWAY_ROUTE_ATTR);
            String routeId = route == null ? "unmatched" : route.getId();
            // The earlier TrustedIdentityHeadersFilter removes client-supplied identity.
            String userId = exchange.getRequest().getHeaders().getFirst("X-User-Id");
            String requestId = exchange.getRequest().getId();
            return chain.filter(exchange)
                    .doOnSuccess(ignored -> log.info(
                            "event=gateway_request_completed service=api-gateway requestId={} userId={} routeId={} method={} status={} durationMs={}",
                            requestId, userId, routeId, exchange.getRequest().getMethod(),
                            exchange.getResponse().getStatusCode() == null ? 200 : exchange.getResponse().getStatusCode().value(),
                            (System.nanoTime() - started) / 1_000_000))
                    .doOnError(error -> log.error(
                            "event=gateway_request_failed service=api-gateway requestId={} userId={} routeId={} errorType={} durationMs={}",
                            requestId, userId, routeId, error.getClass().getSimpleName(),
                            (System.nanoTime() - started) / 1_000_000));
        });
    }

    @Override
    public int getOrder() {
        return -2;
    }
}
