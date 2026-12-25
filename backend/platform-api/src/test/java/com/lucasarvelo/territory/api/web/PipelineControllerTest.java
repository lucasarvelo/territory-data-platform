package com.lucasarvelo.territory.api.web;

import com.lucasarvelo.territory.api.dto.ApiDtos.RefreshResponse;
import com.lucasarvelo.territory.api.error.ApiExceptions.ConflictException;
import com.lucasarvelo.territory.api.error.ApiExceptions.ForbiddenException;
import com.lucasarvelo.territory.api.pipeline.RefreshService;
import com.lucasarvelo.territory.config.PipelineProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PipelineControllerTest {

    @Test
    void returnsAcceptedWhenRefreshStarts() {
        RefreshService refreshService = mock(RefreshService.class);
        when(refreshService.triggerRefresh("MANUAL")).thenReturn(true);
        PipelineController controller = new PipelineController(refreshService, new PipelineProperties());

        ResponseEntity<RefreshResponse> response = controller.refresh();
        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        assertTrue(response.getBody().accepted());
        assertEquals("MANUAL", response.getBody().trigger());
    }

    @Test
    void returnsConflictWhenRefreshAlreadyRunning() {
        RefreshService refreshService = mock(RefreshService.class);
        when(refreshService.triggerRefresh("MANUAL")).thenReturn(false);
        PipelineController controller = new PipelineController(refreshService, new PipelineProperties());

        ConflictException ex = assertThrows(ConflictException.class, controller::refresh);
        assertEquals("refresh_in_progress", ex.error());
    }

    @Test
    void returnsForbiddenWhenManualRefreshDisabled() {
        RefreshService refreshService = mock(RefreshService.class);
        PipelineProperties properties = new PipelineProperties();
        properties.setAllowManualRefresh(false);
        PipelineController controller = new PipelineController(refreshService, properties);

        ForbiddenException ex = assertThrows(ForbiddenException.class, controller::refresh);
        assertEquals("manual_refresh_disabled", ex.error());
    }
}
