package com.lucasarvelo.territory.api.pipeline;

import com.lucasarvelo.territory.config.PipelineProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Optional startup autorun ({@code pipeline.autorun-on-startup=true}, used by docker-compose).
 * Triggers one guarded asynchronous refresh only when the mart is empty, so restarts on a
 * populated database do nothing and jobs never run twice.
 */
@Component
public class StartupRefreshRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupRefreshRunner.class);

    private final PipelineProperties properties;
    private final RefreshService refreshService;

    public StartupRefreshRunner(PipelineProperties properties, RefreshService refreshService) {
        this.properties = properties;
        this.refreshService = refreshService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isAutorunOnStartup()) {
            return;
        }
        if (refreshService.isRunning()) {
            log.info("Startup autorun skipped: a refresh is already running");
            return;
        }
        if (refreshService.hasMartData()) {
            log.info("Startup autorun skipped: mart_territory_profile already populated");
            return;
        }
        boolean accepted = refreshService.triggerRefresh("STARTUP");
        log.info(accepted ? "Startup autorun started" : "Startup autorun not accepted (refresh already running)");
    }
}
