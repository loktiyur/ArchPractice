package archpractice.spike;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HandshakeTest {

  @Test
  void writesThePortAndLeavesNoTempFile(@TempDir Path dir) throws Exception {
    Path target = dir.resolve("handshake");
    Handshake.write(target, 51234);
    Handshake.write(target, 51235); // replaces an existing file
    assertThat(Files.readString(target)).isEqualTo("51235");
    try (var files = Files.list(dir)) {
      assertThat(files).containsExactly(target);
    }
  }
}
