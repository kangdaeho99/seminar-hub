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

    private static final Logger logger = LoggerFactory.getLogger(ViewerStream.class);
    private final SseEmitter sseEmitter = new SseEmitter(Duration.ofMinutes(30).toMillis());
    private final ArrayBlockingQueue<ViewerStatus> arrayBlockingQueuePending = new ArrayBlockingQueue<>(32);
    private final Consumer<ViewerStream> consumerOnClose;
    private final Thread threadWriter = Thread.ofVirtual().name("viewer-sse").unstarted(this::write);

    ViewerStream(Consumer<ViewerStream> consumerOnClose) {
        this.consumerOnClose = consumerOnClose;
        sseEmitter.onCompletion(this::close);
        sseEmitter.onTimeout(this::close);
        sseEmitter.onError(error -> close());
    }

    SseEmitter start(ViewerStatus viewerStatusInitial) {
        arrayBlockingQueuePending.add(viewerStatusInitial);
        threadWriter.start();
        return sseEmitter;
    }

    void enqueue(ViewerStatus viewerStatus) {
        if (!arrayBlockingQueuePending.offer(viewerStatus)) {
            close();
        }
    }

    void close() {
        threadWriter.interrupt();
    }

    private void write() {
        try {
            boolean first = true;
            while (!threadWriter.isInterrupted()) {
                ViewerStatus viewerStatus = arrayBlockingQueuePending.poll(15, TimeUnit.SECONDS);
                if (viewerStatus == null) {
                    sseEmitter.send(SseEmitter.event().comment("heartbeat"));
                    continue;
                }
                SseEmitter.SseEventBuilder sseEventBuilder = SseEmitter.event().name("viewers");
                if (first) {
                    sseEventBuilder.reconnectTime(3_000);
                    first = false;
                }
                sseEmitter.send(sseEventBuilder.data(viewerStatus, MediaType.APPLICATION_JSON));
            }
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
        } catch (IOException ioException) {
            // The servlet container completes failed writes.
            return;
        } catch (IllegalStateException illegalStateException) {
            if (illegalStateException.getCause() != null) {
                logger.warn("Could not encode the viewer event", illegalStateException);
                sseEmitter.completeWithError(illegalStateException);
            }
            return;
        } finally {
            consumerOnClose.accept(this);
        }
        sseEmitter.complete();
    }
}
