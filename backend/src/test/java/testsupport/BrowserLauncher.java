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

    @org.springframework.web.bind.annotation.RestController
    static class DemoLogin {
        @org.springframework.web.bind.annotation.GetMapping(value = "/login", produces = "text/html")
        String login(org.springframework.security.web.csrf.CsrfToken csrf,
                     @org.springframework.web.bind.annotation.RequestParam(required = false) String error) {
            return """
                    <!doctype html>
                    <html lang="en-IN">
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>Demo sign-in · Resolve</title>
                    <style>
                    * { box-sizing: border-box }
                    body { margin: 0; background: #f6f5ef; color: #1d2a22; font: 1rem/1.55 system-ui, sans-serif }
                    main { width: min(calc(100%% - 2rem), 28rem); margin: clamp(2rem, 10vh, 6rem) auto }
                    section { background: #fffefb; border: 1px solid #b9c0b7; border-radius: .8rem; padding: clamp(1.25rem, 5vw, 2rem) }
                    h1 { font: 2.25rem/1.1 Georgia, serif; margin: 0 0 .75rem }
                    p { margin: 0 0 1rem }
                    .brand { display: inline-block; margin-bottom: .9rem; font: 1.45rem Georgia, serif }
                    form { display: grid; gap: .8rem }
                    label { display: grid; gap: .3rem; font-weight: 600 }
                    input, button { min-height: 44px; padding: .55rem .75rem; border: 1px solid #778578; border-radius: .35rem; font: inherit }
                    button { background: #163d2f; color: white; font-weight: 650; cursor: pointer }
                    a { color: #163d2f; text-underline-offset: .15em }
                    :focus-visible { outline: 3px solid #8e4804; outline-offset: 3px }
                    [role=alert] { color: #8e241c }
                    .alternate { margin: 1.25rem 0 0 }
                    </style>
                    <main>
                    <a class="brand" href="%s/">Resolve</a>
                    <section aria-labelledby="heading">
                    <h1>Demo sign-in</h1>
                    <p>Use the fictional account below to try the private case workspace. Please use only sample evidence.</p>
                    %s
                    <form action="/login" method="post">
                    <input type="hidden" name="%s" value="%s">
                    <label>Username <input name="username" autocomplete="username" value="synthetic-shopper" required></label>
                    <label>Password <input type="password" name="password" autocomplete="current-password" required></label>
                    <p>Demo password <code>%s</code></p>
                    <button type="submit">Sign in</button>
                    </form>
                    <p class="alternate"><a href="%s/demo/">Try the demo without signing in</a></p>
                    </section>
                    </main>
                    </html>
                    """.formatted(ORIGIN, error == null ? "" : "<p role='alert'>Sign-in failed. Check the demo credentials and try again.</p>",
                    csrf.getParameterName(), csrf.getToken(), SECRET, ORIGIN);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @org.springframework.context.annotation.Import(DemoLogin.class)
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
                    .formLogin(form -> form.loginPage("/login").permitAll()).build();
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
