# Architecture

```
Transactions (synthetic demo / bank-or-college partner feed)
        |
        v
+---------------- Java core (detection engine) ----------------+
| Watcher   velocity bursts, night activity                    |
| Pattern   split chains, pass-through, round amounts, cut     |
| Graph     sender fan-in structure                            |
| Risk      dormancy awakening, balance pass-through           |
| Reporter  evidence pack (never an accusation)                |
+--------------------------------------------------------------+
        |  score 0-100 + named signals + evidence
        v
Python security service: strict input validation, pseudonymised
identifiers, statistical anomaly layer, Markdown evidence report
        |
        v
HTML/CSS/JS dashboard: score, signals, timeline, awareness warning
        |
        v
HUMAN / BANK decides. CampusMuleGuard never blocks, freezes, or accuses.
```

## Why three languages
- **Java** — banking/fintech backends run on Java. Deterministic, typed,
  testable rules engine; the part a bank would actually integrate.
- **Python** — security tooling, validation, statistics/ML experimentation
  and report generation iterate fastest here.
- **HTML/CSS/JS** — zero-build dashboard anyone can open; scoring mirrored
  exactly so the demo never disagrees with the engine.

## Design principles
1. **Explainable or nothing.** Every point traces to a named signal + evidence.
2. **Deterministic core, statistical layer second.** Rules first; anomaly
   z-score complements, never overrides.
3. **No auto-block.** Detection and decision are separate systems by design.
4. **Zero dependencies in v1.** No supply-chain surface; stdlib only.
5. **Synthetic data only.** No real account/person data in this repo, ever.
