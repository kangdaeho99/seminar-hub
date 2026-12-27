package com.seminarhub.monitoring.mobile.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seminarhub.monitoring.mobile.sse.ViewerSignalSseService;
import jakarta.servlet.AsyncContext;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ViewerSignalControllerTest {

    private final ViewerSignalSseService service = new ViewerSignalSseService();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ViewerSignalController(service)).build();

    @Test
    void registersAndRemovesEachConnectionBySeminar() throws Exception {
        AsyncContext first = subscribe(7);
        AsyncContext second = subscribe(7);
        AsyncContext other = subscribe(8);

        assertTrue(service.hasSubscribers(7));
        assertTrue(service.hasSubscribers(8));

        first.complete();
        assertTrue(service.hasSubscribers(7));
        second.complete();
        assertFalse(service.hasSubscribers(7));
        assertTrue(service.hasSubscribers(8));
        other.complete();
        assertFalse(service.hasSubscribers(8));
    }

    @Test
    void acceptsZeroSeminarId() throws Exception {
        subscribe(0).complete();
    }

    @Test
    void reconnectAcknowledgesLastEventIdAndIssuesANewId() throws Exception {
        MvcResult first = subscribe(7, null);
        String previousId = eventId(first);
        first.getRequest().getAsyncContext().complete();

        MvcResult next = subscribe(7, previousId);
        assertNotEquals(previousId, eventId(next));
        next.getRequest().getAsyncContext().complete();
    }

    private AsyncContext subscribe(long seminarId) throws Exception {
        return subscribe(seminarId, null).getRequest().getAsyncContext();
    }

    private MvcResult subscribe(long seminarId, String lastEventId) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/seminars/{seminarId}/events", seminarId)
            .accept(MediaType.TEXT_EVENT_STREAM);
        String data = "{\"seminarId\":" + seminarId;
        if (lastEventId != null) {
            request.header("Last-Event-ID", lastEventId);
            data += ",\"lastEventId\":\"" + lastEventId + "\"";
        }
        MvcResult result = mvc.perform(request)
            .andExpect(status().isOk())
            .andExpect(request().asyncStarted())
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
            .andExpect(header().string("Cache-Control", "no-cache"))
            .andExpect(header().string("X-Accel-Buffering", "no"))
            .andReturn();
        String id = eventId(result);
        assertFalse(id.isBlank());
        assertEquals("id:" + id + "\nevent:connected\ndata:" + data + "}\n\n", result.getResponse().getContentAsString());
        return result;
    }

    private String eventId(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString().lines().findFirst().orElseThrow().substring(3);
    }
}
