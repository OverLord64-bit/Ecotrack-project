package com.ecotrack.report.web.citizen;

import com.ecotrack.report.service.CollectionPointService;
import com.ecotrack.report.web.dto.CollectionPointResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Citizens can consult the collection points (read only); managing them stays in the agent space. */
@RestController
@RequestMapping("/api/v1/citizen/collection-points")
public class CitizenCollectionPointController {

    private final CollectionPointService collectionPointService;

    public CitizenCollectionPointController(CollectionPointService collectionPointService) {
        this.collectionPointService = collectionPointService;
    }

    @GetMapping
    public List<CollectionPointResponse> findAll() {
        return collectionPointService.findAll()
                .stream()
                .map(CollectionPointResponse::fromEntity)
                .toList();
    }
}
