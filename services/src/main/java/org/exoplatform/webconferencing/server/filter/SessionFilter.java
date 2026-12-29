package org.exoplatform.webconferencing.server.filter;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.web.filter.Filter;
import org.exoplatform.webconferencing.WebConferencingService;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * The Class SessionFilter adds/refreshes webconf session cookie to the response.
 * No cookie is added while the secret key that signs it is not available: a
 * later request adds it.
 */
public class SessionFilter implements Filter {

  /**
   * Do filter.
   *
   * @param request the request
   * @param response the response
   * @param chain the chain
   * @throws IOException Signals that an I/O exception has occurred.
   * @throws ServletException the servlet exception
   */
  @Override
  public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {

    HttpServletRequest httpReq = (HttpServletRequest) request;
    HttpServletResponse httpRes = (HttpServletResponse) response;
    String secretKey = httpReq.getRemoteUser() == null ? null : getSecretKey();
    if (secretKey != null) {
      String sessionToken = Jwts.builder()
                                .setSubject("exo-webconf")
                                .claim("username", httpReq.getRemoteUser())
                                .signWith(Keys.hmacShaKeyFor(secretKey.getBytes()))
                                .compact();
      Cookie cookie = new Cookie(WebConferencingService.SESSION_TOKEN_COOKIE, sessionToken);
      cookie.setPath("/");
      cookie.setMaxAge(2400); // 40 mins
      cookie.setHttpOnly(true);
      cookie.setSecure(request.isSecure());
      httpRes.addCookie(cookie);
    }

    chain.doFilter(request, response);
  }

  private String getSecretKey() {
    ExoContainer container = ExoContainerContext.getCurrentContainer();
    WebConferencingService webconfService =
                                          (WebConferencingService) container.getComponentInstanceOfType(WebConferencingService.class);
    return webconfService.getSecretKeyIfReady();
  }

}
