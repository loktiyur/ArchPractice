package archpractice.spike;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** M2.2: SSE streaming over Spring MVC on virtual threads. */
@RestController
class StreamController {

  private static final Logger log = LoggerFactory.getLogger(StreamController.class);
  static final Duration EMITTER_TIMEOUT = Duration.ofMinutes(5);
  static final Duration PING_EVERY = Duration.ofSeconds(15);
  private static final AtomicInteger IDS = new AtomicInteger();

  /**
   * @param count events to send
   * @param delayMs pause between events
   * @param idleGapSeconds a silent gap (pings only) after half of the events
   * @param timeoutSeconds the emitter timeout (default {@link #EMITTER_TIMEOUT}), to try the timeout path
   */
  record StreamRequest(Integer count, Integer delayMs, Integer idleGapSeconds, Integer timeoutSeconds) {
    Duration timeoutOr() {
      return timeoutSeconds == null ? EMITTER_TIMEOUT : Duration.ofSeconds(Math.clamp(timeoutSeconds, 1, 3600));
    }

    int countOr() {
      return count == null ? 50 : Math.clamp(count, 1, 10_000);
    }

    int delayOr() {
      return delayMs == null ? 100 : Math.clamp(delayMs, 0, 60_000);
    }

    int gapOr() {
      return idleGapSeconds == null ? 0 : Math.clamp(idleGapSeconds, 0, 240);
    }
  }

  private final AsyncTaskExecutor executor;
  private final Set<SseEmitter> active = ConcurrentHashMap.newKeySet();

  /** Boot's applicationTaskExecutor: a virtual-thread SimpleAsyncTaskExecutor when enabled. */
  StreamController(AsyncTaskExecutor applicationTaskExecutor) {
    this.executor = applicationTaskExecutor;
  }

  @PostMapping(
      path = "/spike/stream",
      consumes = MediaType.APPLICATION_JSON_VALUE,
      produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter stream(@RequestBody StreamRequest req) {
    int id = IDS.incrementAndGet();
    log.info("stream#{} request on {} (virtual={})", id, Thread.currentThread(), Thread.currentThread().isVirtual());
    Duration timeout = req.timeoutOr();
    SseEmitter emitter = new SseEmitter(timeout.toMillis());
    AtomicBoolean done = new AtomicBoolean();
    long start = System.nanoTime();

    emitter.onTimeout(() -> {
      log.warn("stream#{} emitter timeout after {}", id, timeout);
      done.set(true);
      emitter.complete();
    });
    emitter.onError(e -> {
      log.info("stream#{} onError: {}", id, e.toString());
      done.set(true);
    });
    emitter.onCompletion(() -> {
      log.info("stream#{} completed after {} ms", id, (System.nanoTime() - start) / 1_000_000);
      done.set(true);
      active.remove(emitter);
    });
    active.add(emitter);

    executor.execute(() -> produce(id, req, emitter, done, start));
    executor.execute(() -> ping(id, emitter, done));
    return emitter;
  }

  /**
   * Ends open streams when the context closes (SIGTERM, parent gone). Without this, Boot's graceful
   * shutdown waits for them (2 s here) and then Tomcat's unloadDelay waits another 2 s.
   */
  @EventListener(ContextClosedEvent.class)
  void closeOpenStreams() {
    if (!active.isEmpty()) {
      log.info("Shutting down: completing {} open stream(s)", active.size());
    }
    for (SseEmitter e : active) {
      try {
        e.send(SseEmitter.event().name("error").data("{\"reason\":\"shutdown\"}"));
      } catch (IOException | IllegalStateException ignored) {
        // The client is gone already.
      }
      e.complete();
    }
  }

  private void produce(int id, StreamRequest req, SseEmitter emitter, AtomicBoolean done, long start) {
    Thread t = Thread.currentThread();
    log.info("stream#{} producer on {} (virtual={})", id, t, t.isVirtual());
    int count = req.countOr();
    try {
      for (int i = 1; i <= count && !done.get(); i++) {
        emitter.send(SseEmitter.event().id(Integer.toString(i)).name("delta").data("token " + i + " of " + count));
        if (i == count / 2 && req.gapOr() > 0) {
          log.info("stream#{} idle gap of {} s after event {}", id, req.gapOr(), i);
          Thread.sleep(Duration.ofSeconds(req.gapOr()));
        } else {
          Thread.sleep(req.delayOr());
        }
      }
      if (!done.get()) {
        emitter.send(SseEmitter.event().name("done").data("{\"events\":" + count + "}"));
        emitter.complete();
      }
    } catch (IOException e) {
      log.info(
          "stream#{} client disconnect detected on write after {} ms: {}",
          id, (System.nanoTime() - start) / 1_000_000, e.toString());
      done.set(true);
    } catch (IllegalStateException e) {
      // Thrown by send() once the emitter is already complete (timeout, error from the ping thread).
      log.info("stream#{} emitter already complete: {}", id, e.getMessage());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      emitter.complete();
    } finally {
      done.set(true);
    }
  }

  private void ping(int id, SseEmitter emitter, AtomicBoolean done) {
    try {
      while (!done.get()) {
        Thread.sleep(PING_EVERY);
        if (done.get()) {
          return;
        }
        emitter.send(SseEmitter.event().comment("ping"));
        log.debug("stream#{} ping", id);
      }
    } catch (IOException e) {
      log.info("stream#{} client disconnect detected on ping: {}", id, e.toString());
      done.set(true);
    } catch (IllegalStateException e) {
      // Emitter already complete.
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
