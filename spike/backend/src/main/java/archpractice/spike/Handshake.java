package archpractice.spike;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * After {@link ApplicationReadyEvent}, writes the port (ASCII digits, no newline) to
 * ARCHPRACTICE_HANDSHAKE_FILE: a temp file in the same folder, then an atomic rename, so the
 * launcher never reads a half-written file.
 */
@Component
class Handshake implements ApplicationListener<ApplicationReadyEvent> {

  private static final Logger log = LoggerFactory.getLogger(Handshake.class);

  private final LaunchProperties props;

  Handshake(LaunchProperties props) {
    this.props = props;
  }

  @Override
  public void onApplicationEvent(ApplicationReadyEvent event) {
    int port =
        ((WebServerApplicationContext) event.getApplicationContext()).getWebServer().getPort();
    if (props.handshakeFile() == null) {
      log.info("Ready on 127.0.0.1:{} (ARCHPRACTICE_HANDSHAKE_FILE not set)", port);
      return;
    }
    Path target = Path.of(props.handshakeFile()).toAbsolutePath();
    write(target, port);
    log.info("Ready on 127.0.0.1:{}; handshake written to {}", port, target);
  }

  static void write(Path target, int port) {
    try {
      Path tmp = Files.createTempFile(target.getParent(), ".handshake-", ".tmp");
      try {
        Files.writeString(tmp, Integer.toString(port), StandardCharsets.US_ASCII);
        Files.move(
            tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } finally {
        Files.deleteIfExists(tmp);
      }
    } catch (IOException e) {
      // Failing here fails startup: the launcher then sees an early exit, not a silent hang.
      throw new UncheckedIOException("Cannot write the handshake file " + target, e);
    }
  }
}
