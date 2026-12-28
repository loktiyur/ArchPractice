package archpractice.spike;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LaunchPropertiesTest {

  @Test
  void refusesMissingOrShortToken() {
    assertThatThrownBy(() -> new LaunchProperties(null, null, null)).hasMessageContaining("not set");
    assertThatThrownBy(() -> new LaunchProperties("", null, null)).hasMessageContaining("not set");
    assertThatThrownBy(() -> new LaunchProperties("x".repeat(31), null, null)).hasMessageContaining("shorter");
  }

  @Test
  void neverPrintsTheToken() {
    String token = "t".repeat(43);
    assertThat(new LaunchProperties(token, "", 1L).toString()).doesNotContain(token);
  }
}
