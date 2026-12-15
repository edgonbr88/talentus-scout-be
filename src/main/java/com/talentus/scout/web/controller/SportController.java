package com.talentus.scout.web.controller;

import com.talentus.scout.service.SportCatalogService;
import com.talentus.scout.web.dto.sport.SportResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sports")
public class SportController {

    private final SportCatalogService sportCatalogService;

    public SportController(SportCatalogService sportCatalogService) {
        this.sportCatalogService = sportCatalogService;
    }

    @GetMapping
    public ResponseEntity<List<SportResponse>> getActiveSports() {
        return ResponseEntity.ok(sportCatalogService.getActiveSports());
    }
}
