package com.seminarhub.monitoring.mobile.sse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.seminarhub.monitoring.mobile.controller.ViewerSignalController;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class ViewerSignalSseServiceTest {

    @Test
    void sendsHeartbeatAsACommentToEveryMember() throws Exception {
        ViewerSignalSseService service = new ViewerSignalSseService();
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ViewerSignalController(service)).build();
        MockHttpServletResponse first = mvc.perform(get("/api/members/1/events")).andReturn().getResponse();
        MockHttpServletResponse second = mvc.perform(get("/api/members/2/events")).andReturn().getResponse();

        service.sendHeartbeat();

        String stream = "event:connected\ndata:\n\n:heartbeat\n\n";
        assertEquals(stream, first.getContentAsString());
        assertEquals(stream, second.getContentAsString());
    }

    @ParameterizedTest
    @ValueSource(classes = {IOException.class, IllegalStateException.class})
    void keepsSendingHeartbeatsAfterOneConnectionCloses(Class<? extends Exception> failure) throws IOException {
        ViewerSignalSseService service = new ViewerSignalSseService();
        try (MockedConstruction<SseEmitter> emitters = mockConstruction(SseEmitter.class)) {
            SseEmitter disconnected = service.subscribe(1L);
            SseEmitter active = service.subscribe(1L);
            clearInvocations(active);
            doThrow(failure).when(disconnected).send(any(SseEmitter.SseEventBuilder.class));

            service.sendHeartbeat();

            verify(active).send(any(SseEmitter.SseEventBuilder.class));
        }
    }

    @ParameterizedTest
    @ValueSource(classes = {IOException.class, IllegalStateException.class})
    void keepsSendingAfterOneConnectionCloses(Class<? extends Exception> failure) throws IOException {
        ViewerSignalSseService service = new ViewerSignalSseService();
        try (MockedConstruction<SseEmitter> emitters = mockConstruction(SseEmitter.class)) {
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
