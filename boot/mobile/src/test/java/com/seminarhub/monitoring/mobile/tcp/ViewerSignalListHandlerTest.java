package com.seminarhub.monitoring.mobile.tcp;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.seminarhub.domain.seminar.repository.SeminarRepository;
import com.seminarhub.monitoring.mobile.controller.ViewerSignalController;
import com.seminarhub.monitoring.mobile.sse.ViewerSignalSseService;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.SeminarViewers;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.ImmediateEventExecutor;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ViewerSignalListHandlerTest {

    @Test
    void checksOnlySubscribedSeminarsAndSendsCountsToEligibleSubscribers() throws Exception {
        SeminarRepository repository = mock(SeminarRepository.class);
        when(repository.existsByIdAndMonitoringEventEligibleTrueAndDeletedAtIsNull(7L)).thenReturn(true);
        ViewerSignalSseService service = new ViewerSignalSseService();
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ViewerSignalController(service)).build();
        MvcResult first = mvc.perform(get("/api/seminars/7/events")).andReturn();
        MvcResult second = mvc.perform(get("/api/seminars/7/events")).andReturn();
        MvcResult ineligible = mvc.perform(get("/api/seminars/8/events")).andReturn();

        ViewerSignalListHandler handler = new ViewerSignalListHandler(repository, service);
        EmbeddedChannel channel = new EmbeddedChannel(handler);
        channel.attr(ViewerSignalListHandler.PROCESSING).set(ImmediateEventExecutor.INSTANCE);
        try {
            channel.writeInbound(MonitoringMessage.newBuilder()
                .setViewerSignalList(ViewerSignalList.newBuilder()
                    .addSeminars(SeminarViewers.newBuilder().setSeminarId(7).addMemberIds(11).addMemberIds(12))
                    .addSeminars(SeminarViewers.newBuilder().setSeminarId(8).addMemberIds(13))
                    .addSeminars(SeminarViewers.newBuilder().setSeminarId(9).addMemberIds(14)))
                .build());
        } finally {
            channel.finishAndReleaseAll();
        }

        verify(repository).existsByIdAndMonitoringEventEligibleTrueAndDeletedAtIsNull(7L);
        verify(repository).existsByIdAndMonitoringEventEligibleTrueAndDeletedAtIsNull(8L);
        verifyNoMoreInteractions(repository);
        assertTrue(first.getResponse().getContentAsString().contains("\"viewerCount\":2"));
        assertTrue(second.getResponse().getContentAsString().contains("\"viewerCount\":2"));
        assertFalse(ineligible.getResponse().getContentAsString().contains("viewerCount"));
    }
}
