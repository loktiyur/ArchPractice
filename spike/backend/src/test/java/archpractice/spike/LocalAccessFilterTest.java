package archpractice.spike;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class LocalAccessFilterTest {

  static final String TOKEN = "0123456789abcdef0123456789abcdef0123456789a";
  final LocalAccessFilter filter =
      new LocalAccessFilter(TOKEN.getBytes(StandardCharsets.UTF_8), () -> 8080);

  MockHttpServletRequest request(String host, String auth) {
    MockHttpServletRequest r = new MockHttpServletRequest("GET", "/actuator/health");
    r.removeHeader("Host");
    if (host != null) r.addHeader("Host", host);
    if (auth != null) r.addHeader("Authorization", auth);
    return r;
  }

  @Test
  void acceptsTokenWithLoopbackHosts() {
    assertThat(filter.rejectionReason(request("127.0.0.1:8080", "Bearer " + TOKEN))).isNull();
    assertThat(filter.rejectionReason(request("localhost:8080", "Bearer " + TOKEN))).isNull();
  }

  @Test
  void rejectsBadTokens() {
    assertThat(filter.rejectionReason(request("127.0.0.1:8080", null))).isEqualTo("missing bearer token");
    assertThat(filter.rejectionReason(request("127.0.0.1:8080", TOKEN))).isEqualTo("missing bearer token");
    assertThat(filter.rejectionReason(request("127.0.0.1:8080", "Bearer x" + TOKEN))).isEqualTo("wrong token");
    assertThat(filter.rejectionReason(request("127.0.0.1:8080", "Bearer " + TOKEN.substring(1)))).isEqualTo("wrong token");
    assertThat(filter.rejectionReason(request("127.0.0.1:8080", "Bearer "))).isEqualTo("wrong token");
  }

  @Test
  void rejectsBadHostsAndAnyOrigin() {
    String auth = "Bearer " + TOKEN;
    assertThat(filter.rejectionReason(request(null, auth))).isEqualTo("wrong Host");
    assertThat(filter.rejectionReason(request("127.0.0.1:9999", auth))).isEqualTo("wrong Host");
    assertThat(filter.rejectionReason(request("127.0.0.1", auth))).isEqualTo("wrong Host");
    assertThat(filter.rejectionReason(request("evil.example:8080", auth))).isEqualTo("wrong Host");
    MockHttpServletRequest withOrigin = request("127.0.0.1:8080", auth);
    withOrigin.addHeader("Origin", "http://127.0.0.1:8080");
    assertThat(filter.rejectionReason(withOrigin)).isEqualTo("Origin header present");
  }

  @Test
  void writesProblemJsonAndStopsTheChain() throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();
    filter.doFilter(request("127.0.0.1:8080", "Bearer wrong"), response, chain);
    assertThat(response.getStatus()).isEqualTo(401);
    assertThat(response.getContentType()).startsWith("application/problem+json");
    assertThat(response.getContentAsString()).contains("urn:archpractice:problem:unauthorized");
    assertThat(chain.getRequest()).isNull();
  }
}
