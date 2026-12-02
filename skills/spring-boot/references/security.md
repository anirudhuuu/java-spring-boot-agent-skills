# Security

## Filter chain

Declare a `SecurityFilterChain` bean. Deny by default, open what must be public.

```java
@Configuration
@EnableMethodSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())          // only for stateless token APIs, never for cookie sessions
                .build();
    }
}
```

- Don't extend `WebSecurityConfigurerAdapter`; it was removed.
- For token-based APIs, act as an OAuth2 resource server (JWT) rather than writing your own token filter.
- Keep CSRF protection on for browser apps that use session cookies.

## Authorisation

- Check permissions on the server for every request; hiding a button is not security.
- Check **ownership**, not only role: user A must not read user B's order by changing the id.

```java
@PreAuthorize("hasRole('ADMIN') or @orderAccess.isOwner(#id, authentication)")
OrderResponse get(long id) { ... }
```

- Prefer method security on service methods for business rules; URL rules for coarse access.

## Passwords and secrets

- Hash passwords with `PasswordEncoderFactories.createDelegatingPasswordEncoder()` (bcrypt by default). Never store or log plain passwords.
- Secrets come from the environment or a secret manager (Vault, cloud secret stores), never from committed files.
- Don't log tokens, passwords, full card numbers or personal data. Mask them in `toString()` of request records.

## Common holes

| Hole | Fix |
|---|---|
| Entities bound straight from requests (mass assignment) | Request DTOs with only the allowed fields |
| SQL/JPQL built with string concatenation | Bind parameters |
| `permitAll()` on `/**` "for now" | Deny by default |
| Actuator endpoints exposed publicly | Expose only `health` and `info` publicly; secure the rest or use a separate management port |
| Detailed errors (stack traces) returned to clients | `ProblemDetail` with safe messages |
| CORS `allowedOrigins("*")` with credentials | List exact origins |
| Outdated dependencies | OWASP Dependency-Check or GitHub Dependabot in CI |
