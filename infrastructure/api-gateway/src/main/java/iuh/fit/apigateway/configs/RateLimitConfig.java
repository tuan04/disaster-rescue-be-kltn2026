package iuh.fit.apigateway.configs;

import iuh.fit.apigateway.support.ClientIpResolver;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;

@Configuration
public class RateLimitConfig {
    @Bean
    public KeyResolver ipKeyResolver(ClientIpResolver resolver) {
        return exchange -> Mono.justOrEmpty(resolver.resolve(exchange.getRequest()))
                .map(ip -> "ip:" + ip);
    }

    @Bean
    @Primary
    public KeyResolver clientKeyResolver(ClientIpResolver resolver) {
        return exchange -> exchange.getPrincipal()
                .ofType(JwtAuthenticationToken.class)
                .filter(JwtAuthenticationToken::isAuthenticated)
                .map(authentication -> "user:" + authentication.getName())
                .switchIfEmpty(Mono.defer(() ->
                        Mono.justOrEmpty(resolver.resolve(exchange.getRequest()))
                                .map(ip -> "ip:" + ip)));
    }
}
