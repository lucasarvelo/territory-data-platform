package com.lucasarvelo.territory.api.web;

import com.lucasarvelo.territory.api.dto.ApiDtos.RefreshResponse;
import com.lucasarvelo.territory.api.error.ApiExceptions.ConflictException;
import com.lucasarvelo.territory.api.error.ApiExceptions.ForbiddenException;
import com.lucasarvelo.territory.api.pipeline.RefreshService;
import com.lucasarvelo.territory.config.PipelineProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class PipelineController {

    private final RefreshService refreshService;
    private final PipelineProperties properties;

    public PipelineController(RefreshService refreshService, PipelineProperties properties) {
        this.refreshService = refreshService;
        this.properties = properties;
    }

    @PostMapping("/pipeline/refresh")
    public ResponseEntity<RefreshResponse> refresh() {
        if (!properties.isAllowManualRefresh()) {
            throw new ForbiddenException("manual_refresh_disabled", "Manual refresh is disabled for this deployment");
        }
        if (!refreshService.triggerRefresh("MANUAL")) {
            throw new ConflictException("refresh_in_progress", "A refresh is already running");
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new RefreshResponse(true, "MANUAL", "Pipeline refresh started"));
    }
}
