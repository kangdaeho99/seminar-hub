package com.seminarhub.monitoring.mobile;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Each SSE connection has one ordered writer and a bounded backlog. */
final class ViewerStream {

    private static final Logger log = LoggerFactory.getLogger(ViewerStream.class);
    private final SseEmitter emitter = new SseEmitter(Duration.ofMinutes(30).toMillis());
    private final ArrayBlockingQueue<ViewerStatus> pending = new ArrayBlockingQueue<>(32);
    private final Consumer<ViewerStream> onClose;
    private final Thread writer = Thread.ofVirtual().name("viewer-sse").unstarted(this::write);

    ViewerStream(Consumer<ViewerStream> onClose) {
        this.onClose = onClose;
        emitter.onCompletion(this::close);
        emitter.onTimeout(this::close);
        emitter.onError(error -> close());
    }

    SseEmitter start(ViewerStatus initial) {
        pending.add(initial);
        writer.start();
        return emitter;
    }

    void enqueue(ViewerStatus status) {
        if (!pending.offer(status)) {
            close();
        }
    }

    void close() {
        writer.interrupt();
    }

    private void write() {
        try {
            boolean first = true;
            while (!writer.isInterrupted()) {
                ViewerStatus status = pending.poll(15, TimeUnit.SECONDS);
                if (status == null) {
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                    continue;
                }
                var event = SseEmitter.event().name("viewers");
                if (first) {
                    event.reconnectTime(3_000);
                    first = false;
                }
                emitter.send(event.data(status, MediaType.APPLICATION_JSON));
            }
        } catch (InterruptedException closed) {
            Thread.currentThread().interrupt();
        } catch (IOException disconnected) {
            // The servlet container completes failed writes.
            return;
        } catch (IllegalStateException failure) {
            if (failure.getCause() != null) {
                log.warn("Could not encode the viewer event", failure);
                emitter.completeWithError(failure);
            }
            return;
        } finally {
            onClose.accept(this);
        }
        emitter.complete();
    }
}
