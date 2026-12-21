package com.campusmuleguard.engine;

import com.campusmuleguard.agents.Agents.*;
import com.campusmuleguard.model.*;
import com.campusmuleguard.model.RiskAssessment.Signal;
import java.time.Instant;
import java.util.*;

/** Orchestrates the five agents and caps the score at 100. Deterministic and explainable:
 *  every point in the score traces to a named signal with evidence. */
public final class RiskEngine {
    private final WatcherAgent watcher = new WatcherAgent();
    private final PatternAgent pattern = new PatternAgent();
    private final GraphAgent graph = new GraphAgent();
    private final RiskAgent risk = new RiskAgent();
    private final ReporterAgent reporter = new ReporterAgent();

    public RiskAssessment assess(String accountId, List<Transaction> txns, Instant lastActivityBeforeWindow) {
        Objects.requireNonNull(accountId); Objects.requireNonNull(txns);
        // Dedupe by transaction id: a replayed/duplicated feed row must not
        // inflate a burst. First occurrence wins.
        Map<String, Transaction> byId = new LinkedHashMap<>();
        txns.stream().filter(t -> t.accountId().equals(accountId))
                .forEach(t -> byId.putIfAbsent(t.id(), t));
        List<Transaction> sorted = byId.values().stream()
                .sorted(Comparator.comparing(Transaction::timestamp)).toList();
        List<Signal> signals = new ArrayList<>();
        signals.addAll(watcher.inspect(sorted));
        signals.addAll(pattern.inspect(sorted));
        signals.addAll(graph.inspect(sorted));
        signals.addAll(risk.inspect(sorted, lastActivityBeforeWindow));
        int score = Math.min(100, signals.stream().mapToInt(Signal::points).sum());
        RiskAssessment.Level level = RiskAssessment.levelFor(score);
        String rec = switch (level) {
            case RED -> "Escalate to bank fraud team / cybercrime report with evidence pack. Do not auto-block.";
            case YELLOW -> "Watchlist + customer awareness check (possible account renting).";
            case GREEN -> "No action. Normal behaviour.";
        };
        return new RiskAssessment(accountId, score, level, List.copyOf(signals), rec);
    }

    public String evidenceReport(RiskAssessment a) {
        return reporter.report(a.accountId(), a.score(), a.level().name(), a.signals())
                + "Recommendation: " + a.recommendation() + "\n";
    }
}
