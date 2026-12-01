package com.pukarpuri.jobtracker.sponsor;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sponsors")
public class SponsorController {

    private final SponsorService service;

    public SponsorController(SponsorService service) {
        this.service = service;
    }

    /** GET /api/sponsors/lookup?company=Best Buy */
    @GetMapping("/lookup")
    public SponsorLookup lookup(@RequestParam String company) {
        return service.lookup(company);
    }
}
