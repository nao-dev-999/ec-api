package com.example.ecapi.config;

import com.example.ecapi.exception.FilterErrorResponseWriter;
import com.example.ecapi.filter.RateLimitingFilter;
import com.example.ecapi.filter.RequestLoggingFilter;
import com.example.ecapi.filter.RequestTracingFilter;
import com.example.ecapi.helper.MessageHelper;
import com.example.ecapi.service.auth.CustomerUserDetailsService;
import com.example.ecapi.service.auth.UserDetailsServiceImpl;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import jakarta.servlet.Filter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String ROLE_CUSTOMER = "CUSTOMER";

    private final MessageHelper messageHelper;
    private final ProxyManager<byte[]> rateLimitProxyManager;
    private final JsonMapper jsonMapper;

    @Value("${app.cors.allowed-origins:http://localhost:3000}")
    private List<String> allowedOrigins;

    // 負荷試験でレートリミッターの制約を切り離して純粋なAPI/DB性能を計測したい場合、
    // 試験対象環境でのみ APP_RATE_LIMITING_ENABLED=false を設定する(本番では変更しないこと)。
    @Value("${app.rate-limiting.enabled:true}")
    private boolean rateLimitingEnabled;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) {
        var errorResponseWriter = new FilterErrorResponseWriter(messageHelper, jsonMapper);
        http.cors(cors -> cors.configurationSource(corsConfigurationSource()))
                // CSRF対策はCookie(same-site=Lax、application.yml)と許可オリジンを絞ったCORSで代替。
                // クロスサイトのフォーム送信ではセッションCookieが付与されず、
                // 許可外オリジンからのcredentials付きJSONリクエストはCORSでブロックされる。
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        sm -> sm.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(
                        auth ->
                                auth
                                        // Swagger UIを認証不要に追加。
                                        // 公開有無自体はapplication.ymlのspringdoc.*.enabled
                                        // (APP_SWAGGER_ENABLED)で制御しており、無効な環境では
                                        // このパスは404になるためここでの許可は無害。
                                        .requestMatchers("/swagger-ui/**", "/v3/api-docs/**")
                                        .permitAll()
                                        // ALB/ECSのヘルスチェック
                                        .requestMatchers("/actuator/health/**")
                                        .permitAll()
                                        .requestMatchers("/api/auth/**")
                                        .permitAll()
                                        // 商品参照は全員可（作成・更新・削除は ADMIN のみ）
                                        .requestMatchers("/api/customer/products/**")
                                        .permitAll()
                                        .requestMatchers("/api/customer/auth/**")
                                        .permitAll()
                                        .requestMatchers("/api/customer/cart/**")
                                        .hasRole(ROLE_CUSTOMER)
                                        .requestMatchers("/api/customer/me/**")
                                        .hasRole(ROLE_CUSTOMER)
                                        // レビューの参照(/api/customer/products/{id}/reviews)は
                                        // 上の /api/customer/products/** ルールで既に permitAll。
                                        // 投稿・編集・削除のみここでCUSTOMER必須にする。
                                        .requestMatchers("/api/customer/reviews/**")
                                        .hasRole(ROLE_CUSTOMER)
                                        .requestMatchers("/api/customer/wishlist/**")
                                        .hasRole(ROLE_CUSTOMER)
                                        .requestMatchers("/api/customer/coupons/**")
                                        .hasRole(ROLE_CUSTOMER)
                                        .requestMatchers("/api/customer/shipping-addresses/**")
                                        .hasRole(ROLE_CUSTOMER)
                                        .requestMatchers("/api/orders/**")
                                        .hasRole(ROLE_CUSTOMER)
                                        .requestMatchers("/api/admin/**")
                                        .hasAnyRole("ADMIN", "PRODUCT_MANAGER", "SALES")
                                        .anyRequest()
                                        .denyAll())
                .exceptionHandling(
                        ex ->
                                ex.authenticationEntryPoint(errorResponseWriter)
                                        .accessDeniedHandler(errorResponseWriter));

        // 3つとも SecurityContextHolderFilter の後に置く。前に置くと SecurityContext がまだセッションから
        // 読み込まれておらず、ログイン済みでも未認証に見える（MDC の userId が入らず、レート制限も常に IP 単位になる）。
        // 認可（AuthorizationFilter）よりは前なので、401/403 の応答にも X-Request-Id は付く。
        //   SecurityContextHolderFilter → RequestTracingFilter → RateLimitingFilter →
        // RequestLoggingFilter
        // （Spring Security のフィルター順序解決は参照先クラスが登録済みであることを要求するため、この順で登録する）
        http.addFilterAfter(new RequestTracingFilter(), SecurityContextHolderFilter.class);
        Class<? extends Filter> loggingAfter = RequestTracingFilter.class;
        if (rateLimitingEnabled) {
            // レート制限はログイン処理（AuthenticationManager の照合）・Controller より前で弾く
            http.addFilterAfter(
                    new RateLimitingFilter(rateLimitProxyManager, errorResponseWriter),
                    RequestTracingFilter.class);
            loggingAfter = RateLimitingFilter.class;
        }
        http.addFilterAfter(new RequestLoggingFilter(), loggingAfter);

        return http.build();
    }

    private CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    @Primary
    public AuthenticationManager authenticationManager(
            UserDetailsServiceImpl userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean
    public HttpSessionSecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean("customerAuthenticationManager")
    public AuthenticationManager customerAuthenticationManager(
            CustomerUserDetailsService customerUserDetailsService,
            PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(customerUserDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }
}
