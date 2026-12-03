package cn.veryai.arcreactor.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/** Supplies the test user for protected endpoints in the local profile. */
final class LocalTestUserFilter extends OncePerRequestFilter {
  private final SecurityContextRepository repository;
  private final RequestMatcher publicEndpoints;

  LocalTestUserFilter(SecurityContextRepository repository, RequestMatcher publicEndpoints) {
    this.repository = repository;
    this.publicEndpoints = publicEndpoints;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return publicEndpoints.matches(request);
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
      FilterChain chain) throws ServletException, IOException {
    String userId = request.getHeader("X-TEST-USERID");
    if (userId != null && !userId.isBlank() && userId.strip().length() <= 255) {
      var authentication = new PreAuthenticatedAuthenticationToken(
          userId.strip(), null, AuthorityUtils.NO_AUTHORITIES);
      var context = SecurityContextHolder.createEmptyContext();
      context.setAuthentication(authentication);
      SecurityContextHolder.setContext(context);
      // Restore the identity on ASYNC/ERROR dispatches without creating an HTTP session.
      repository.saveContext(context, request, response);
    }
    chain.doFilter(request, response);
  }
}
