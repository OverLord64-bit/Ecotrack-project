package com.ecotrack.report.service;

public record CollectionPlannedEvent(String collectionId) {

    public CollectionPlannedEvent {
        if (collectionId == null || collectionId.isBlank()) {
            throw new IllegalArgumentException(
                    "Collection ID must not be blank"
            );
        }
    }
}