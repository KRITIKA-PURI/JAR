package com.ratelimiter.ui;

import com.ratelimiter.metrics.UserStats;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleLongProperty;

/**
 * One row of the live per-user table. JavaFX properties let the table redraw a
 * cell by itself when a value changes, so rows are updated in place each tick.
 */
public class UserStatsRow {

    private final ReadOnlyStringWrapper userId;
    private final LongProperty total = new SimpleLongProperty();
    private final LongProperty accepted = new SimpleLongProperty();
    private final LongProperty rejected = new SimpleLongProperty();
    private final DoubleProperty acceptanceRate = new SimpleDoubleProperty();

    public UserStatsRow(UserStats stats) {
        this.userId = new ReadOnlyStringWrapper(stats.userId());
        update(stats);
    }

    public final void update(UserStats stats) {
        total.set(stats.total());
        accepted.set(stats.accepted());
        rejected.set(stats.rejected());
        acceptanceRate.set(stats.acceptanceRate());
    }

    public String getUserId() {
        return userId.get();
    }

    public ReadOnlyStringProperty userIdProperty() {
        return userId.getReadOnlyProperty();
    }

    public LongProperty totalProperty() {
        return total;
    }

    public LongProperty acceptedProperty() {
        return accepted;
    }

    public LongProperty rejectedProperty() {
        return rejected;
    }

    public DoubleProperty acceptanceRateProperty() {
        return acceptanceRate;
    }
}
