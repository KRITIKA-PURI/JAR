package com.ratelimiter.metrics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UserStatsTest {

    private static List<String> ids(List<UserStats> stats) {
        return stats.stream().map(UserStats::userId).toList();
    }

    @Test
    void naturalOrderPutsUser2BeforeUser10() {
        List<UserStats> stats = new ArrayList<>(List.of(
                new UserStats("user-10", 0, 0), new UserStats("user-2", 0, 0),
                new UserStats("user-1", 0, 0), new UserStats("admin", 0, 0)));

        stats.sort(UserStats.BY_USER_ID);

        assertEquals(List.of("admin", "user-1", "user-2", "user-10"), ids(stats));
    }

    @Test
    void byRejectedDescendingThenById() {
        List<UserStats> stats = new ArrayList<>(List.of(
                new UserStats("user-1", 5, 1), new UserStats("user-3", 5, 9), new UserStats("user-2", 5, 9)));

        stats.sort(UserStats.BY_REJECTED_DESC);

        assertEquals(List.of("user-2", "user-3", "user-1"), ids(stats));
    }

    @Test
    void totalsAndRate() {
        UserStats stats = new UserStats("user-1", 3, 1);
        assertEquals(4, stats.total());
        assertEquals(75.0, stats.acceptanceRate());
    }
}
