package archpractice.spike;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "archpractice.token=" + SpikeApplicationIT.TOKEN)
class SpikeApplicationIT {

  static final String TOKEN = "it-token-0123456789abcdef0123456789abcdef";
  final HttpClient http = HttpClient.newHttpClient();

  @LocalServerPort int port;

  HttpRequest.Builder req(String path) {
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
  }

  @Test
  void healthNeedsTheToken(CapturedOutput output) throws Exception {
    var ok = http.send(req("/actuator/health").header("Authorization", "Bearer " + TOKEN).build(),
        HttpResponse.BodyHandlers.ofString());
    assertThat(ok.statusCode()).isEqualTo(200);
    assertThat(ok.body()).contains("\"UP\"");

    var none = http.send(req("/actuator/health").build(), HttpResponse.BodyHandlers.ofString());
    assertThat(none.statusCode()).isEqualTo(401);
    var unknown = http.send(req("/nope").header("Authorization", "Bearer wrong").build(),
        HttpResponse.BodyHandlers.ofString());
    assertThat(unknown.statusCode()).isEqualTo(401);
    assertThat(output.getAll()).doesNotContain(TOKEN);
  }

  @Test
  void streamsEventsOnAVirtualThread(CapturedOutput output) throws Exception {
    var res = http.send(req("/spike/stream")
            .header("Authorization", "Bearer " + TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"count\":3,\"delayMs\":10}"))
            .build(),
        HttpResponse.BodyHandlers.ofLines());
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).startsWith("text/event-stream"));
    var lines = res.body().toList();
    assertThat(lines).filteredOn(l -> l.startsWith("event:delta")).hasSize(3);
    assertThat(lines).contains("event:done");
    assertThat(output.getAll()).contains("producer on VirtualThread").contains("(virtual=true)");
  }
}
