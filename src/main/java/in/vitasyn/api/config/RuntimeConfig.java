package in.vitasyn.api.config;

import in.vitasyn.api.security.SessionActivityInterceptor;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class RuntimeConfig {
    @Bean
    InitializingBean validateSecurityConfiguration(AppProperties properties) {
        return () -> {
            String secret = properties.getSecurity().getJwtSecret();
            if (!StringUtils.hasText(secret) || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
                throw new IllegalStateException("JWT_SECRET must contain at least 32 bytes.");
            }
            if (properties.getSecurity().getJwtTtl() == null
                    || properties.getSecurity().getJwtTtl().isNegative()
                    || properties.getSecurity().getJwtTtl().isZero()
                    || properties.getSecurity().getJwtTtl().compareTo(java.time.Duration.ofDays(7)) > 0) {
                throw new IllegalStateException("JWT_TTL must be greater than zero and no longer than 7 days.");
            }
        };
    }

    @Bean
    SecretKey jwtSigningKey(AppProperties properties) {
        byte[] keyBytes = properties.getSecurity().getJwtSecret().getBytes(StandardCharsets.UTF_8);
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    @Bean
    WebMvcConfigurer corsConfigurer(
            AppProperties properties, SessionActivityInterceptor sessionActivityInterceptor) {
        List<String> allowedOrigins = Arrays.stream(
                        StringUtils.hasText(properties.getCors().getAllowedOrigins())
                                ? properties.getCors().getAllowedOrigins().split(",")
                                : new String[0])
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
        if (allowedOrigins.stream().anyMatch("*"::equals)) {
            throw new IllegalStateException("Wildcard CORS origins are not allowed.");
        }
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/api/**")
                        .allowedOrigins(allowedOrigins.toArray(String[]::new))
                        .allowedMethods(HttpMethod.GET.name(), HttpMethod.POST.name(), HttpMethod.OPTIONS.name())
                        .allowedHeaders("Authorization", "Content-Type")
                        .maxAge(3600);
            }

            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(sessionActivityInterceptor).addPathPatterns("/api/**");
            }
        };
    }
}
