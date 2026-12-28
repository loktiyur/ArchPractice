package archpractice.spike;

import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

@Configuration(proxyBeanMethods = false)
class LocalAccessConfig {

  /** The port the server actually bound; -1 until the web server is up (so Host never matches). */
  static final class BoundPort implements ApplicationListener<WebServerInitializedEvent> {
    private volatile int port = -1;

    @Override
    public void onApplicationEvent(WebServerInitializedEvent event) {
      port = event.getWebServer().getPort();
    }

    int get() {
      return port;
    }
  }

  @Bean
  BoundPort boundPort() {
    return new BoundPort();
  }

  /** A Filter bean is registered by Boot for all paths; first in the chain. */
  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  LocalAccessFilter localAccessFilter(LaunchProperties props, BoundPort boundPort) {
    return new LocalAccessFilter(props.tokenBytes(), boundPort::get);
  }
}
