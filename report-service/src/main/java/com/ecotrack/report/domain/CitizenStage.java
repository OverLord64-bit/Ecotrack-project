package com.ecotrack.report.domain;

/**
 * The progress of a report as a citizen sees it. Internal workflow states (PENDING_PLANNING after a planning outage,
 * municipal transmission, ...) are deliberately folded away: the citizen only follows the collection itself.
 */
public enum CitizenStage {
    /** Received and waiting to be handled. */
    RECEIVED,
    /** A collection is scheduled. */
    SCHEDULED,
    /** The collection team is on site. */
    IN_PROGRESS,
    /** The waste has been collected. */
    COLLECTED,
    /** The report was closed without a collection. */
    CLOSED;

    public static CitizenStage of(ReportStatus status) {
        if (status == null) {
            return RECEIVED;
        }
        return switch (status) {
            case SUBMITTED, PENDING_PLANNING -> RECEIVED;
            case PLANNED -> SCHEDULED;
            case IN_PROGRESS -> IN_PROGRESS;
            case RESOLVED -> COLLECTED;
            case REJECTED -> CLOSED;
        };
    }
}
