package com.lucasarvelo.territory.api.pipeline;

import com.lucasarvelo.territory.config.PipelineProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StartupRefreshRunnerTest {

    private final ApplicationArguments args = mock(ApplicationArguments.class);

    @Test
    void doesNothingWhenAutorunDisabled() {
        PipelineProperties properties = new PipelineProperties();
        RefreshService refreshService = mock(RefreshService.class);
        new StartupRefreshRunner(properties, refreshService).run(args);
        verifyNoInteractions(refreshService);
    }

    @Test
    void skipsWhenMartAlreadyPopulated() {
        PipelineProperties properties = new PipelineProperties();
        properties.setAutorunOnStartup(true);
        RefreshService refreshService = mock(RefreshService.class);
        when(refreshService.isRunning()).thenReturn(false);
        when(refreshService.hasMartData()).thenReturn(true);

        new StartupRefreshRunner(properties, refreshService).run(args);

        verify(refreshService).hasMartData();
        verify(refreshService, never()).triggerRefresh(anyString());
    }

    @Test
    void skipsWhenRefreshAlreadyRunning() {
        PipelineProperties properties = new PipelineProperties();
        properties.setAutorunOnStartup(true);
        RefreshService refreshService = mock(RefreshService.class);
        when(refreshService.isRunning()).thenReturn(true);

        new StartupRefreshRunner(properties, refreshService).run(args);

        verify(refreshService, never()).hasMartData();
        verify(refreshService, never()).triggerRefresh(anyString());
    }

    @Test
    void triggersSingleStartupRefreshOnEmptyMart() {
        PipelineProperties properties = new PipelineProperties();
        properties.setAutorunOnStartup(true);
        RefreshService refreshService = mock(RefreshService.class);
        when(refreshService.isRunning()).thenReturn(false);
        when(refreshService.hasMartData()).thenReturn(false);
        when(refreshService.triggerRefresh("STARTUP")).thenReturn(true);

        new StartupRefreshRunner(properties, refreshService).run(args);

        verify(refreshService).triggerRefresh("STARTUP");
    }
}
