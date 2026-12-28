package archpractice.spike;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.function.IntSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Local API protection (ADR 0022 §6, §2.2): a plain servlet filter, no Spring Security.
 *
 * <p>Every path, the actuator and unknown paths included: an {@code Origin} header, a wrong
 * {@code Host} or a missing or wrong bearer token gives 401 problem JSON, written here.
 */
public class LocalAccessFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(LocalAccessFilter.class);
  private static final String BEARER = "Bearer ";

  private final byte[] expectedToken;
  private final IntSupplier port;

  /**
   * @param port the port actually bound; read per request, because it is known only after the web
   *     server has started
   */
  public LocalAccessFilter(byte[] expectedToken, IntSupplier port) {
    this.expectedToken = expectedToken.clone();
    this.port = port;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String reason = rejectionReason(request);
    if (reason != null) {
      // The reason only; never the header values.
      log.warn("Rejected {} {}: {}", request.getMethod(), request.getRequestURI(), reason);
      writeUnauthorized(request, response);
      return;
    }
    chain.doFilter(request, response);
  }

  String rejectionReason(HttpServletRequest request) {
    if (request.getHeader("Origin") != null) {
      return "Origin header present";
    }
    String host = request.getHeader("Host");
    int p = port.getAsInt();
    if (host == null || !(host.equals("127.0.0.1:" + p) || host.equals("localhost:" + p))) {
      return "wrong Host";
    }
    String auth = request.getHeader("Authorization");
    if (auth == null || !auth.startsWith(BEARER)) {
      return "missing bearer token";
    }
    byte[] given = auth.substring(BEARER.length()).getBytes(StandardCharsets.UTF_8);
    // Time depends only on the length of the first argument, the expected token.
    if (!MessageDigest.isEqual(expectedToken, given)) {
      return "wrong token";
    }
    return null;
  }

  private static void writeUnauthorized(HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    response.setContentType("application/problem+json");
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    // The path is not echoed back, to keep the body free of request input.
    response
        .getWriter()
        .write(
            "{\"type\":\"urn:archpractice:problem:unauthorized\","
                + "\"title\":\"Unauthorized\",\"status\":401}");
  }
}
