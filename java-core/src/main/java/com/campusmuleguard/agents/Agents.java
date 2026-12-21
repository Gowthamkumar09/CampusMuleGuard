package com.campusmuleguard.agents;

import com.campusmuleguard.model.RiskAssessment.Signal;
import com.campusmuleguard.model.Transaction;
import java.time.*;
import java.util.*;

/**
 * Five focused agents. Each agent sees the same transaction window and emits
 * evidence-backed signals only. No agent blocks anything: the Risk agent
 * scores, a human/bank decides. That separation is deliberate and legal.
 *
 * Stress-hardened: rolling windows are two-pointer O(n) (was O(n^2));
 * burst span is strictly under 60 minutes; split chain, pass-through and
 * sender fan-in are time-bounded so year-old activity cannot combine into
 * a false alert. Mirrors the Python service rules.
 */
public final class Agents {
    private Agents() {}
    static final Duration WINDOW = Duration.ofMinutes(60);
    static final Duration RAPID = Duration.ofHours(24);

    /** Largest count in any [t, t+window) span of a time-sorted list. O(n). */
    static int maxInWindow(List<Transaction> sorted, Duration window) {
        int best = 0, left = 0;
        for (int right = 0; right < sorted.size(); right++) {
            while (Duration.between(sorted.get(left).timestamp(),
                    sorted.get(right).timestamp()).compareTo(window) >= 0) left++;
            best = Math.max(best, right - left + 1);
        }
        return best;
    }

    /** Watcher: velocity bursts inside any rolling 60-minute window. */
    public static final class WatcherAgent {
        public List<Signal> inspect(List<Transaction> txns) {
            List<Signal> out = new ArrayList<>();
            List<Transaction> ins = txns.stream().filter(Transaction::isIn)
                    .sorted(Comparator.comparing(Transaction::timestamp)).toList();
            int maxInWindow = maxInWindow(ins, WINDOW);
            if (maxInWindow >= 20)
                out.add(new Signal("INCOMING_BURST", "Watcher", 30,
                        maxInWindow + " incoming transfers in under 60 minutes (threshold 20)"));
            long night = txns.stream().filter(t -> {
                int h = t.timestamp().atZone(ZoneId.of("Asia/Kolkata")).getHour();
                return h >= 1 && h < 4;
            }).count();
            if (night >= 5)
                out.add(new Signal("NIGHT_BURST", "Watcher", 5, night + " transfers between 01:00-04:00 IST"));
            return out;
        }
    }

    /** Pattern: split-outgoing chains, round amounts, pass-through speed. */
    public static final class PatternAgent {
        public List<Signal> inspect(List<Transaction> txns) {
            List<Signal> out = new ArrayList<>();
            List<Transaction> ins = txns.stream().filter(Transaction::isIn)
                    .sorted(Comparator.comparing(Transaction::timestamp)).toList();
            List<Transaction> outs = txns.stream().filter(Transaction::isOut)
                    .sorted(Comparator.comparing(Transaction::timestamp)).toList();
            List<Transaction> splitBand = outs.stream()
                    .filter(t -> t.amountInr() >= 4000 && t.amountInr() <= 6000).toList();
            int splitChain = maxInWindow(splitBand, WINDOW);
            if (splitChain >= 3)
                out.add(new Signal("SPLIT_OUTGOING_CHAIN", "Pattern", 25,
                        splitChain + " outgoing transfers in the Rs.4,000-6,000 split band within 60 minutes (classic Rs.5,000 splits)"));
            long totalIn = ins.stream().mapToLong(Transaction::amountInr).sum();
            long rapidOut = 0;
            if (!ins.isEmpty()) {
                Instant firstIn = ins.get(0).timestamp();
                Instant deadline = ins.get(ins.size() - 1).timestamp().plus(RAPID);
                rapidOut = outs.stream()
                        .filter(t -> !t.timestamp().isBefore(firstIn) && !t.timestamp().isAfter(deadline))
                        .mapToLong(Transaction::amountInr).sum();
            }
            if (totalIn > 0 && rapidOut >= 0.90 * totalIn) {
                out.add(new Signal("RAPID_PASS_THROUGH", "Pattern", 25,
                        "Rs." + rapidOut + " of Rs." + totalIn + " received was sent out within 24h (>=90%)"));
                double retained = (double) (totalIn - rapidOut) / totalIn;
                if (retained >= 0.02 && retained <= 0.05)
                    out.add(new Signal("COMMISSION_CUT", "Pattern", 5,
                            "Retained " + String.format(Locale.ROOT, "%.1f", retained * 100)
                                    + "% - consistent with a mule commission cut"));
            }
            if (txns.size() >= 5) {
                double roundRatio = (double) txns.stream().filter(Transaction::isRoundAmount).count() / txns.size();
                if (roundRatio >= 0.70)
                    out.add(new Signal("ROUND_AMOUNTS", "Pattern", 10,
                            Math.round(roundRatio * 100) + "% of amounts are exact round thousands"));
            }
            return out;
        }
    }

    /** Graph: counterparty fan-in structure within any 24h window. */
    public static final class GraphAgent {
        public List<Signal> inspect(List<Transaction> txns) {
            List<Signal> out = new ArrayList<>();
            List<Transaction> ins = txns.stream().filter(Transaction::isIn)
                    .sorted(Comparator.comparing(Transaction::timestamp)).toList();
            Map<String, Integer> counts = new HashMap<>();
            int best = 0, left = 0;
            for (int right = 0; right < ins.size(); right++) {
                counts.merge(ins.get(right).counterpartyId(), 1, Integer::sum);
                while (Duration.between(ins.get(left).timestamp(),
                        ins.get(right).timestamp()).compareTo(RAPID) >= 0) {
                    String cp = ins.get(left++).counterpartyId();
                    if (counts.merge(cp, -1, Integer::sum) == 0) counts.remove(cp);
                }
                best = Math.max(best, counts.size());
            }
            if (best >= 15)
                out.add(new Signal("MANY_NEW_SENDERS", "Graph", 10,
                        best + " distinct senders into one account within 24h (threshold 15)"));
            return out;
        }
    }

    /** Risk: dormancy + balance behaviour, then final scoring is done by the engine. */
    public static final class RiskAgent {
        public List<Signal> inspect(List<Transaction> txns, Instant lastActivityBeforeWindow) {
            List<Signal> out = new ArrayList<>();
            if (!txns.isEmpty() && lastActivityBeforeWindow != null) {
                Instant first = txns.stream().map(Transaction::timestamp).min(Instant::compareTo).orElseThrow();
                long dormantDays = Duration.between(lastActivityBeforeWindow, first).toDays();
                long volume = txns.stream().mapToLong(Transaction::amountInr).sum();
                if (dormantDays >= 30 && volume >= 100_000)
                    out.add(new Signal("DORMANT_AWAKENING", "Risk", 5,
                            "Dormant " + dormantDays + " days, then Rs." + volume + " volume"));
            }
            if (!txns.isEmpty()) {
                Transaction last = txns.stream().max(Comparator.comparing(Transaction::timestamp)).orElseThrow();
                long volume = txns.stream().mapToLong(Transaction::amountInr).sum();
                if (volume >= 100_000 && last.balanceAfterInr() <= 1000)
                    out.add(new Signal("BALANCE_PASS_THROUGH", "Risk", 5,
                            "Rs." + volume + " moved, closing balance only Rs." + last.balanceAfterInr()));
            }
            return out;
        }
    }

    /** Reporter: human-readable evidence pack. Never an accusation, always evidence. */
    public static final class ReporterAgent {
        public String report(String accountId, int score, String level, List<Signal> signals) {
            StringBuilder sb = new StringBuilder();
            sb.append("CAMPUSMULEGUARD EVIDENCE REPORT\nAccount (pseudonymised): ").append(accountId)
              .append("\nRisk score: ").append(score).append("/100  Level: ").append(level).append("\nSignals:\n");
            if (signals.isEmpty()) sb.append("  - none\n");
            for (Signal s : signals)
                sb.append("  - [").append(s.agent()).append("] ").append(s.code())
                  .append(" (+").append(s.points()).append("): ").append(s.evidence()).append("\n");
            sb.append("Action: human/bank review only. CampusMuleGuard never auto-blocks funds.\n");
            return sb.toString();
        }
    }
}
