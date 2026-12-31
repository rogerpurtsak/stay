package com.stay.analytics;

/** Behavioural events of the core loop (create trip → invite → swipe → match). Wire names are stable. */
public enum AnalyticsEvent {
    TRIP_CREATED("trip_created"),
    FRIEND_JOINED("friend_joined"),
    SWIPE_MADE("swipe_made"),
    LIKE_MADE("like_made"),
    MATCH_CREATED("match_created"),
    BOOKING_BUTTON_CLICKED("booking_button_clicked"),
    TRIP_UPDATED("trip_updated"),
    TRIP_FILTERS_CHANGED("trip_filters_changed"),
    TRIP_DELETED("trip_deleted");

    private final String wireName;

    AnalyticsEvent(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    /** Events a client is allowed to report; everything else is emitted by the server itself. */
    public static AnalyticsEvent clientReportable(String wireName) {
        return BOOKING_BUTTON_CLICKED.wireName.equals(wireName) ? BOOKING_BUTTON_CLICKED : null;
    }
}
