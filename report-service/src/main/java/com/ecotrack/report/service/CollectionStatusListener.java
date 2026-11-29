package com.ecotrack.report.service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class CollectionStatusListener {

    private final CollectionStatusHandler collectionStatusHandler;

    public CollectionStatusListener(
            CollectionStatusHandler collectionStatusHandler) {
        this.collectionStatusHandler = collectionStatusHandler;
    }

    @Async("taskExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCollectionPlanned(CollectionPlannedEvent event) {
        collectionStatusHandler.watchCollection(event.collectionId());
    }
}