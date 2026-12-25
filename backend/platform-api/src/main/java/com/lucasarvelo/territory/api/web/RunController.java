package com.lucasarvelo.territory.api.web;

import com.lucasarvelo.territory.api.dto.ApiDtos.RunDetail;
import com.lucasarvelo.territory.api.dto.ApiDtos.RunsResponse;
import com.lucasarvelo.territory.api.service.RunService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class RunController {

    private final RunService runService;

    public RunController(RunService runService) {
        this.runService = runService;
    }

    @GetMapping("/runs")
    public RunsResponse runs(@RequestParam(defaultValue = "20") int limit) {
        return runService.list(limit);
    }

    @GetMapping("/runs/{id}")
    public RunDetail run(@PathVariable long id) {
        return runService.detail(id);
    }
}
