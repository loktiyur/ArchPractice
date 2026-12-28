package archpractice.spike;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * Exits when the process ARCHPRACTICE_PARENT_PID is gone (§5.6 "App dies").
 *
 * <p>Polls every {@link #POLL_EVERY} instead of {@code ProcessHandle.onExit()}: for a process that
 * is not our child, the JDK's onExit polls with a growing sleep (300 ms + 30 ms a round, up to 5 s),
 * so after a few minutes of uptime it alone can take 5 s to notice. The start time is compared too,
 * so a reused PID counts as gone.
 */
@Component
class ParentWatch implements ApplicationListener<ApplicationStartedEvent> {

  private static final Logger log = LoggerFactory.getLogger(ParentWatch.class);
  static final Duration POLL_EVERY = Duration.ofMillis(500);
  static final Duration HARD_EXIT_AFTER = Duration.ofSeconds(3);

  private final LaunchProperties props;

  ParentWatch(LaunchProperties props) {
    this.props = props;
  }

  @Override
  public void onApplicationEvent(ApplicationStartedEvent event) {
    Long pid = props.parentPid();
    if (pid == null) {
      log.info("ARCHPRACTICE_PARENT_PID not set; parent watch off");
      return;
    }
    ConfigurableApplicationContext ctx = event.getApplicationContext();
    Optional<Instant> started = startOf(pid);
    if (started.isEmpty()) {
      log.warn("Parent process {} is already gone; exiting", pid);
      exit(ctx);
      return;
    }
    log.info("Watching parent process {} (every {} ms)", pid, POLL_EVERY.toMillis());
    Thread.ofPlatform().daemon().name("parent-watch").start(() -> {
      try {
        while (startOf(pid).equals(started)) {
          Thread.sleep(POLL_EVERY);
        }
      } catch (InterruptedException e) {
        return;
      }
      log.warn("Parent process {} is gone; exiting", pid);
      exit(ctx);
    });
  }

  /** The start time of a live process, or empty if it is gone. */
  private static Optional<Instant> startOf(long pid) {
    return ProcessHandle.of(pid)
        .filter(ProcessHandle::isAlive)
        .map(h -> h.info().startInstant().orElse(Instant.EPOCH));
  }

  private static void exit(ConfigurableApplicationContext ctx) {
    // Safety net: if a graceful close hangs (open streams, a stuck bean), halt anyway.
    Thread.ofPlatform().daemon().name("parent-watch-halt").start(() -> {
      try {
        Thread.sleep(HARD_EXIT_AFTER);
      } catch (InterruptedException e) {
        return;
      }
      log.error("Graceful exit took over {}; halting", HARD_EXIT_AFTER);
      Runtime.getRuntime().halt(3);
    });
    System.exit(SpringApplication.exit(ctx, () -> 0));
  }
}
