package testsupport;

import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.proc.SecurityContext;
import in.resolve.ResolveApplication;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;

public class BrowserLauncher {
    public static final String ORIGIN = "http://localhost:18080";
    public static final String ISSUER = "http://localhost:18081";
    private static final String CLIENT = "resolve-synthetic-test";
    private static final String SECRET = "synthetic-test-only";

    public static ConfigurableApplicationContext startIssuer() {
        return new SpringApplicationBuilder(Issuer.class).run(
                "--spring.config.name=resolve-synthetic-issuer", "--server.address=127.0.0.1", "--server.port=18081",
                "--server.servlet.session.cookie.name=RESOLVE_TEST_ISSUER");
    }

    public static void main(String[] args) {
        var issuer = startIssuer();
        try {
            new SpringApplicationBuilder(ResolveApplication.class).run(
                    "--server.port=18080", "--resolve.origin=" + ORIGIN,
                    "--server.servlet.session.cookie.secure=false",
                    "--spring.security.oauth2.client.provider.resolve.issuer-uri=" + ISSUER,
                    "--spring.security.oauth2.client.registration.resolve.redirect-uri="
                            + ORIGIN + "/login/oauth2/code/resolve",
                    "--spring.security.oauth2.client.registration.resolve.client-id=" + CLIENT,
                    "--spring.security.oauth2.client.registration.resolve.client-secret=" + SECRET);
        } catch (RuntimeException exception) {
            issuer.close();
            throw exception;
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    static class Issuer {
        @Bean
        @Order(1)
        SecurityFilterChain issuerSecurity(HttpSecurity http) throws Exception {
            var authorization = new org.springframework.security.config.annotation.web.configurers.oauth2.server
                    .authorization.OAuth2AuthorizationServerConfigurer();
            http.securityMatcher(authorization.getEndpointsMatcher())
                    .with(authorization, server -> server.oidc(Customizer.withDefaults()))
                    .authorizeHttpRequests(rules -> rules.anyRequest().authenticated())
                    .exceptionHandling(errors -> errors.defaultAuthenticationEntryPointFor(
                            new LoginUrlAuthenticationEntryPoint("/login"), request ->
                                    request.getRequestURI().equals("/oauth2/authorize")));
            return http.build();
        }

        @Bean
        SecurityFilterChain issuerLogin(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(rules -> rules.anyRequest().authenticated())
                    .formLogin(Customizer.withDefaults()).build();
        }

        @Bean
        InMemoryUserDetailsManager users() {
            return new InMemoryUserDetailsManager(User.withUsername("synthetic-shopper")
                    .password("{noop}synthetic-local-only").roles("USER").build());
        }

        @Bean
        InMemoryRegisteredClientRepository clients() {
            return new InMemoryRegisteredClientRepository(RegisteredClient.withId(CLIENT).clientId(CLIENT)
                    .clientSecret("{noop}" + SECRET).clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri(ORIGIN + "/login/oauth2/code/resolve").scope("openid").build());
        }

        @Bean
        AuthorizationServerSettings issuerSettings() {
            return AuthorizationServerSettings.builder().issuer(ISSUER).build();
        }

        @Bean
        JWKSource<SecurityContext> keys() throws Exception {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            var pair = generator.generateKeyPair();
            var key = new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                    .privateKey((RSAPrivateKey) pair.getPrivate()).keyID("synthetic-resolve").build();
            return new ImmutableJWKSet<>(new JWKSet(key));
        }
    }
}
