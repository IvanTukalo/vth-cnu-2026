package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RatingChange;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

import java.util.List;

/**
 * Application service orchestrating match submission, cross-service coordination,
 * compensating transactions, and match history queries.
 */
@Singleton
public class MatchApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MatchApplicationService.class);

    private final MatchRepository matchRepository;
    private final RankCalculatorClient rankClient;
    private final RosterServiceClient rosterClient;

    public record SubmitMatchCommand(
            String rosterId,
            String playerId,
            String mapName,
            boolean isWin,
            int roundMargin,
            int kills,
            int deaths,
            int assists,
            int combatScore,
            boolean isAfk) {}

    @Inject
    public MatchApplicationService(
            MatchRepository matchRepository,
            RankCalculatorClient rankClient,
            RosterServiceClient rosterClient) {
        this.matchRepository = matchRepository;
        this.rankClient = rankClient;
        this.rosterClient = rosterClient;
    }

    public Match submitMatch(SubmitMatchCommand command, String authToken) {
        // 1. Fail-fast roster status check
        verifyRosterIsLocked(command.rosterId(), authToken);

        // 2. Validate domain player stats before remote rank calculation
        PlayerStats stats = new PlayerStats(
            command.kills(),
            command.deaths(),
            command.assists(),
            command.combatScore(),
            command.isAfk()
        );

        // 3. Calculate rating via Rank Calculator service
        var rankRes = rankClient.calculateRating(new RankCalculatorClient.RankCalculationRequest(
            command.isWin(),
            command.roundMargin(),
            stats.kills(),
            stats.deaths(),
            stats.assists(),
            stats.combatScore(),
            stats.isAfk()
        ));
        log.info("submitMatch - rank calc: deltaRR={}, tierStatus={}", rankRes.deltaRR(), rankRes.tierStatus());

        RatingChange ratingChange = new RatingChange(rankRes.deltaRR(), rankRes.tierStatus());

        // 4. Construct Match aggregate (validates roundMargin, mapName, rosterId, playerId)
        Match match = Match.recordNew(
            command.rosterId(),
            command.mapName(),
            command.isWin(),
            command.roundMargin(),
            command.playerId(),
            stats,
            ratingChange
        );

        // 5. Archive roster FIRST (outside DB transaction)
        //    If archive fails, no match is persisted — atomicity preserved
        archiveRoster(match.getRosterId(), authToken);

        // 6. Persist match in DB transaction; compensate by unarchiving on failure
        try {
            matchRepository.save(match);
        } catch (Exception e) {
            compensateUnarchive(match.getRosterId(), authToken);
            throw new MatchPersistenceException("Failed to persist match: " + e.getMessage(), e);
        }

        log.info("submitMatch - match recorded: matchId={}", match.getId().value());
        return match;
    }

    public List<MatchHistoryEntry> getMatchHistory(String playerId) {
        return matchRepository.findHistoryByPlayerId(playerId);
    }

    private void verifyRosterIsLocked(String rosterId, String authToken) {
        try {
            var roster = rosterClient.getRoster(rosterId, authToken);
            if ("ARCHIVED".equals(roster.status())) {
                log.warn("submitMatch - roster {} is ARCHIVED (already submitted), rejecting", rosterId);
                throw new DomainException(
                    "ROSTER_ALREADY_ARCHIVED",
                    "Match already submitted for roster " + rosterId
                );
            }
            if (!"LOCKED".equals(roster.status())) {
                log.warn("submitMatch - roster {} is {} (not LOCKED), rejecting", rosterId, roster.status());
                throw new DomainException(
                    "ROSTER_NOT_LOCKED",
                    "Roster must be LOCKED before match submission (current status: " + roster.status() + ")"
                );
            }
        } catch (DomainException e) {
            throw e;
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 404) {
                throw new DomainException(
                    "ROSTER_NOT_FOUND",
                    "Roster not found for roster " + rosterId
                );
            }
            throw new DomainException(
                "ROSTER_VERIFICATION_FAILED",
                "Could not verify roster status for roster " + rosterId + ": " + e.getMessage()
            );
        } catch (Exception e) {
            throw new DomainException(
                "ROSTER_VERIFICATION_FAILED",
                "Could not verify roster status for roster " + rosterId + ": " + e.getMessage()
            );
        }
    }

    private void archiveRoster(String rosterId, String authToken) {
        try {
            rosterClient.archiveRoster(rosterId, authToken);
            log.info("submitMatch - roster {} archived", rosterId);
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 409) {
                log.warn("submitMatch - roster {} already archived (409), client inconsistent", rosterId);
                throw new DomainException(
                    "ROSTER_ALREADY_ARCHIVED",
                    "Match already submitted for roster " + rosterId
                );
            }
            log.warn("submitMatch - failed to archive roster {}: {}", rosterId, e.getMessage());
            throw new DomainException(
                "ROSTER_ARCHIVE_FAILED",
                "Failed to archive roster " + rosterId + ": " + e.getMessage()
            );
        } catch (Exception e) {
            log.warn("submitMatch - failed to archive roster {}: {}", rosterId, e.getMessage());
            throw new DomainException(
                "ROSTER_ARCHIVE_FAILED",
                "Failed to archive roster " + rosterId + ": " + e.getMessage()
            );
        }
    }

    private void compensateUnarchive(String rosterId, String authToken) {
        try {
            rosterClient.unarchiveRoster(rosterId, authToken);
            log.info("submitMatch - compensated: roster {} unarchived", rosterId);
        } catch (Exception ignored) {
            log.warn("submitMatch - compensation failed for roster {}: {}", rosterId, ignored.getMessage());
        }
    }
}
