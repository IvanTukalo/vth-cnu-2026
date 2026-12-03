package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchOutcome;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RatingChange;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pure Domain Unit Tests: Match Aggregate & Value Objects")
class MatchAggregateTest {

    @Test
    @DisplayName("GIVEN valid inputs WHEN recording a new match THEN creates Match aggregate with generated ID")
    void shouldRecordValidMatch() {
        var stats = new PlayerStats(22, 12, 5, 310, false);
        var rating = new RatingChange(25, "PROMOTED");

        Match match = Match.recordNew("r-101", "Ascent", true, 5, "p-001", stats, rating);

        assertNotNull(match.getId());
        assertEquals("r-101", match.getRosterId());
        assertEquals("Ascent", match.getMapName());
        assertEquals(MatchOutcome.WIN, match.getOutcome());
        assertEquals(5, match.getRoundMargin());
        assertEquals("p-001", match.getPlayerResult().getPlayerId());
        assertEquals(25, match.getPlayerResult().getRatingChange().deltaRR());
    }

    @Test
    @DisplayName("GIVEN roundMargin outside 1..13 WHEN recording match THEN throws INVALID_ROUND_MARGIN")
    void shouldRejectInvalidRoundMargin() {
        var stats = new PlayerStats(15, 10, 4, 240, false);
        var rating = new RatingChange(18, "MAINTAINED");

        DomainException exLow = assertThrows(DomainException.class,
            () -> Match.recordNew("r-101", "Ascent", true, 0, "p-001", stats, rating));
        assertEquals("INVALID_ROUND_MARGIN", exLow.getCode());

        DomainException exHigh = assertThrows(DomainException.class,
            () -> Match.recordNew("r-101", "Ascent", false, 14, "p-001", stats, rating));
        assertEquals("INVALID_ROUND_MARGIN", exHigh.getCode());
    }

    @Test
    @DisplayName("GIVEN negative player statistics WHEN creating PlayerStats THEN throws INVALID_PLAYER_STATS")
    void shouldRejectNegativeStats() {
        DomainException ex = assertThrows(DomainException.class,
            () -> new PlayerStats(-1, 10, 4, 200, false));
        assertEquals("INVALID_PLAYER_STATS", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN deaths exceeding 24 WHEN creating PlayerStats THEN throws IMPOSSIBLE_MATCH_STATS")
    void shouldRejectImpossibleDeathsCount() {
        DomainException ex = assertThrows(DomainException.class,
            () -> new PlayerStats(20, 25, 3, 250, false));
        assertEquals("IMPOSSIBLE_MATCH_STATS", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN blank map name WHEN recording match THEN throws INVALID_MAP_NAME")
    void shouldRejectBlankMapName() {
        var stats = new PlayerStats(15, 10, 4, 240, false);
        var rating = new RatingChange(18, "MAINTAINED");

        DomainException ex = assertThrows(DomainException.class,
            () -> Match.recordNew("r-101", "   ", true, 4, "p-001", stats, rating));
        assertEquals("INVALID_MAP_NAME", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN two MatchId or RatingChange Value Objects with identical values WHEN compared THEN are equal")
    void shouldCompareValueObjectsByValue() {
        var id1 = new MatchId("m-001");
        var id2 = new MatchId("  m-001 ");
        assertEquals(id1, id2);
        assertEquals(id1.hashCode(), id2.hashCode());

        var rc1 = new RatingChange(25, "PROMOTED");
        var rc2 = new RatingChange(25, "  PROMOTED ");
        assertEquals(rc1, rc2);
        assertEquals(rc1.hashCode(), rc2.hashCode());
    }
}
