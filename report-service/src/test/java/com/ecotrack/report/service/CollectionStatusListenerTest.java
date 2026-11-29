package com.ecotrack.report.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

class CollectionStatusListenerTest {

    private FakeCollectionStatusHandler handler;
    private CollectionStatusListener listener;

    @BeforeEach
    void setUp() {
        handler = new FakeCollectionStatusHandler();
        listener = new CollectionStatusListener(handler);
    }

    @Test
    void shouldDelegateCollectionIdToStatusHandler() {
        String collectionId =
                "33333333-3333-4333-8333-333333333333";

        listener.onCollectionPlanned(
                new CollectionPlannedEvent(collectionId)
        );

        assertEquals(1, handler.calls);
        assertEquals(collectionId, handler.lastCollectionId);
    }

    @Test
    void shouldRunListenerAsynchronously() throws NoSuchMethodException {
        Method method = CollectionStatusListener.class.getMethod(
                "onCollectionPlanned",
                CollectionPlannedEvent.class
        );

        Async async = method.getAnnotation(Async.class);

        assertNotNull(async);
        assertEquals("taskExecutor", async.value());
    }

    @Test
    void shouldListenOnlyAfterTransactionCommit()
            throws NoSuchMethodException {

        Method method = CollectionStatusListener.class.getMethod(
                "onCollectionPlanned",
                CollectionPlannedEvent.class
        );

        TransactionalEventListener annotation =
                method.getAnnotation(TransactionalEventListener.class);

        assertNotNull(annotation);
        assertEquals(
                TransactionPhase.AFTER_COMMIT,
                annotation.phase()
        );
    }

    private static class FakeCollectionStatusHandler
            extends CollectionStatusHandler {

        private int calls;
        private String lastCollectionId;

        FakeCollectionStatusHandler() {
            super(null, null, null, null);
        }

        @Override
        public void watchCollection(String collectionId) {
            calls++;
            lastCollectionId = collectionId;
        }
    }
}