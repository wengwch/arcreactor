package cn.veryai.arcreactor.config;

import static org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.pathPattern;
import static org.springframework.security.web.util.matcher.RequestMatchers.anyOf;

import cn.veryai.arcreactor.service.EnvironmentProfileService;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

  private static final Map<String, Set<HttpMethod>> PUBLIC_METHODS_BY_PATH = Map.of(
      "/api/v1/gpu-types", Set.of(HttpMethod.GET, HttpMethod.HEAD),
      "/api/v1/hypervisor-types", Set.of(HttpMethod.GET, HttpMethod.HEAD),
      "/api/v1/hypervisor-types/{id}", Set.of(HttpMethod.GET, HttpMethod.HEAD),
      "/api/v1/regions", Set.of(HttpMethod.GET, HttpMethod.HEAD),
      "/api/v1/regions/{id}", Set.of(HttpMethod.GET, HttpMethod.HEAD));
  private static final RequestMatcher INTERNAL_API = pathPattern("/iapi/**");
  private static final RequestMatcher API_DOCUMENTATION = anyOf(
      pathPattern("/v3/api-docs/**"), pathPattern("/v3/api-docs.yaml"),
      pathPattern("/swagger-ui.html"), pathPattern("/swagger-ui/**"));

  @Bean
  SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, EnvironmentProfileService environmentProfileService)
      throws Exception {
    boolean local = environmentProfileService.isLocalProfile();
    RequestMatcher api = anyOf(pathPattern("/api/**"), INTERNAL_API,
        pathPattern("/.well-known/oauth-protected-resource/**"));
    RequestMatcher publicEndpoints = publicEndpoints(local);
    http.securityMatcher(anyOf(api, API_DOCUMENTATION))
        .cors(Customizer.withDefaults())
        .csrf(csrf -> csrf.ignoringRequestMatchers(api))
        .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(authorize -> authorize
            .requestMatchers(publicEndpoints).permitAll()
            .anyRequest().authenticated());

    if (local) {
      var repository = new RequestAttributeSecurityContextRepository();
      http.securityContext(context -> context.securityContextRepository(repository))
          .addFilterAfter(new LocalTestUserFilter(repository, publicEndpoints),
              SecurityContextHolderFilter.class)
          .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(
              new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
    } else {
      http.oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()));
    }
    return http.build();
  }

  private static RequestMatcher publicEndpoints(boolean local) {
    var matchers = new ArrayList<RequestMatcher>();
    matchers.add(API_DOCUMENTATION);
    PUBLIC_METHODS_BY_PATH.forEach((path, methods) ->
        methods.forEach(method -> matchers.add(pathPattern(method, path))));
    if (local) {
      matchers.add(INTERNAL_API);
    }
    return new OrRequestMatcher(matchers);
  }

  static boolean isPublicApiOperation(String path, HttpMethod method) {
    return PUBLIC_METHODS_BY_PATH.getOrDefault(path, Set.of()).contains(method);
  }

  @Bean
  OAuth2AuthorizedClientManager authorizedClientManager(
      ClientRegistrationRepository clientRegistrationRepository,
      OAuth2AuthorizedClientService authorizedClientService) {
    OAuth2AuthorizedClientProvider authorizedClientProvider =
        OAuth2AuthorizedClientProviderBuilder.builder().clientCredentials().build();
    AuthorizedClientServiceOAuth2AuthorizedClientManager authorizedClientManager =
        new AuthorizedClientServiceOAuth2AuthorizedClientManager(
            clientRegistrationRepository, authorizedClientService);
    authorizedClientManager.setAuthorizedClientProvider(authorizedClientProvider);
    return authorizedClientManager;
  }
}
