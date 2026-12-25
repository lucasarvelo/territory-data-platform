package com.lucasarvelo.territory.api.web;

import com.lucasarvelo.territory.api.dto.ApiDtos.OverviewResponse;
import com.lucasarvelo.territory.api.service.OverviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class OverviewController {

    private final OverviewService overviewService;

    public OverviewController(OverviewService overviewService) {
        this.overviewService = overviewService;
    }

    @GetMapping("/overview")
    public OverviewResponse overview() {
        return overviewService.overview();
    }
}
