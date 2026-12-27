package com.seminarhub.monitoring.mobile.sse;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class ViewerSignalSseServiceTest {

    @ParameterizedTest
    @ValueSource(classes = {IOException.class, IllegalStateException.class})
    void keepsSendingAfterOneConnectionCloses(Class<? extends Exception> failure) throws IOException {
        ViewerSignalSseService service = new ViewerSignalSseService();
        try (var emitters = mockConstruction(SseEmitter.class)) {
            SseEmitter disconnected = service.subscribe(1L);
            SseEmitter active = service.subscribe(1L);
            doThrow(failure).when(disconnected).send(10L);

            service.send(10L, 1L);
            service.send(20L, 1L);

            verify(active).send(10L);
            verify(active).send(20L);
        }
    }
}
