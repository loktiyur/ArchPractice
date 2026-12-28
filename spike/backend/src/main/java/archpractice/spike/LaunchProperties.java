package archpractice.spike;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The launcher contract (§5.6, §6.3), mapped from ARCHPRACTICE_* in application.yml.
 *
 * <p>The token is checked here, so a missing or short token stops startup. {@code toString} never
 * shows it.
 */
@ConfigurationProperties("archpractice")
public record LaunchProperties(String token, String handshakeFile, Long parentPid) {

  static final int MIN_TOKEN_BYTES = 32;

  public LaunchProperties {
    if (token == null || token.isBlank()) {
      throw new IllegalStateException("ARCHPRACTICE_TOKEN is not set; refusing to start");
    }
    if (token.getBytes(StandardCharsets.UTF_8).length < MIN_TOKEN_BYTES) {
      throw new IllegalStateException(
          "ARCHPRACTICE_TOKEN is shorter than " + MIN_TOKEN_BYTES + " bytes; refusing to start");
    }
    if (handshakeFile != null && handshakeFile.isBlank()) {
      handshakeFile = null;
    }
  }

  byte[] tokenBytes() {
    return token.getBytes(StandardCharsets.UTF_8);
  }

  @Override
  public String toString() {
    return "LaunchProperties[token=<redacted>, handshakeFile="
        + handshakeFile
        + ", parentPid="
        + parentPid
        + "]";
  }
}
