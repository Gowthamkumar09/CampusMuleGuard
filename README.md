# 🛡️ CampusMuleGuard

### Multi-agent mule-account detection for the student-account-renting epidemic.

[![CI](https://github.com/Gowthamkumar09/CampusMuleGuard/actions/workflows/ci.yml/badge.svg)](https://github.com/Gowthamkumar09/CampusMuleGuard/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-21-orange)
![Python](https://img.shields.io/badge/Python-3.12-blue)
![JS](https://img.shields.io/badge/UI-HTML%2FCSS%2FJS-yellow)
![License](https://img.shields.io/badge/License-MIT-green)
![Data](https://img.shields.io/badge/Data-100%25%20synthetic-purple)

> **The scam:** a student is offered ₹5,000 commission to "just receive and
> forward" money through their bank/UPI account. Betting and laundering money
> floods in, splits out in ₹5,000 chains, and the account looks clean — until
> the police arrive at the student's door, not the gang's.
>
> **CampusMuleGuard** watches for exactly that fingerprint with five cooperating
> agents, scores it 0–100 with evidence for every point, and produces a
> report a bank fraud team or cybercrime cell can act on.
>
> **It never auto-blocks.** Detection is ours. The decision belongs to
> humans and banks. That line is not a limitation — it is the design.

---

## ⚡ The fingerprint (scoring rules)

| Signal | Agent | Points | Trigger |
|---|---|---:|---|
| `INCOMING_BURST` | Watcher | +30 | **20+ incoming transfers in < 1 hour** |
| `SPLIT_OUTGOING_CHAIN` | Pattern | +25 | **3+ ₹4,000–6,000 split transfers out within 60 min** |
| `RAPID_PASS_THROUGH` | Pattern | +25 | ≥90% of received money sent out within 24h |
| `MANY_NEW_SENDERS` | Graph | +10 | 15+ distinct senders into one account within 24h |
| `ROUND_AMOUNTS` | Pattern | +10 | ≥70% exact round-thousand amounts |
| `NIGHT_BURST` | Watcher | +5 | 5+ transfers 01:00–04:00 IST |
| `COMMISSION_CUT` | Pattern | +5 | Retains exactly 2–5% (the mule's cut) |
| `DORMANT_AWAKENING` | Risk | +5 | 30+ dormant days → ₹1L+ volume |
| `BALANCE_PASS_THROUGH` | Risk | +5 | ₹1L+ moved, balance ends near zero |

**Score capped at 100.** 🔴 70+ RED escalate · 🟡 40–69 YELLOW watchlist ·
🟢 <40 GREEN normal. Every point traces to a named signal with evidence —
no black box, no vibes.

**Demo verdict:** normal student scores **0 GREEN**. Mule pattern scores
**100 RED** with all five core signals firing.

## 🤖 The five agents

| Agent | Job |
|---|---|
| **Watcher** | Velocity: rolling 60-minute windows, night bursts |
| **Pattern** | Split chains, pass-through speed, round amounts, commission cut |
| **Graph** | Counterparty structure: sender fan-in |
| **Risk** | Dormancy awakening, balance behaviour |
| **Reporter** | Evidence pack a human can verify in minutes |

## 🏗️ Architecture — why Java + Python + JS

- **Java core** (`java-core/`) — the detection engine. Banking runs on Java;
  deterministic, typed, zero-dependency rules a bank could actually integrate.
- **Python service** (`python-service/`) — security layer: strict input
  validation, SHA-256 pseudonymisation, statistical anomaly z-score,
  Markdown evidence reports. Stdlib only.
- **Dashboard** (`ui/`) — HTML/CSS/JS, zero build step, scoring mirrored
  exactly so the demo never disagrees with the engine.

Full design: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) ·
[docs/SECURITY.md](docs/SECURITY.md) ·
[docs/ETHICS_AND_LEGAL.md](docs/ETHICS_AND_LEGAL.md)

## 🚀 Run it

**Java engine + tests** (JDK 17+):
```bash
./run-java.sh          # Linux/macOS
run-java.bat           # Windows
```

**Python analysis:**
```bash
python3 python-service/campusmuleguard_security.py data/mule_transactions.json
python3 python-service/campusmuleguard_security.py data/normal_transactions.json
python3 -m unittest discover -s python-service/tests -v
```

**Dashboard:** open `ui/index.html` in any browser. Click *Normal student*,
then *Mule pattern*. Watch the score do the talking.

## 🧪 Tests

- Java: 15 checks — normal GREEN, mule RED, each core signal, score cap,
  empty-account safety, 19/20 + 60-minute boundaries, duplicate-id and
  slow-pass-through regressions. Non-zero exit on failure; CI enforced.
- Python: 20 tests — RED/GREEN verdicts, pseudonymisation, strict input
  rejection, boundaries (19/20/21 incoming, 59/60/61 min, split-band
  edges), duplicates, mixed accounts, unicode IDs, 100k stress.
- JS: 10 checks in CI (`node ui/tests/app.test.js`) — same boundaries,
  reversed-timestamp and duplicate regressions, 100k stress.

## 📈 Capability (measured, stress-tested 2026-12-21)

Synthetic mixed IN/OUT data, this repo's engines, single thread:

| Transactions | Python `analyse` | JS `analyse` |
|---:|---:|---:|
| 10,000 | 0.02s | 0.01s |
| 50,000 | 0.12s | 0.05s |
| 100,000 | 0.25s | 0.08s |

Rolling windows are two-pointer O(n); input is capped at 100,000 rows /
25 MB. Honest limits: rules engine, not a trained model — no precision/
recall claim until labelled data exists; Java throughput is CI-verified
for correctness, not benchmarked here.

## 🔒 Security & ethics (non-negotiable)

- **Synthetic data only.** No real account, person, or bank data in this repo.
- **No auto-block, no accusations.** A score is a review trigger, not a verdict.
- **No network calls, no scraping** of banks or payment apps.
- **Pseudonymised reports** — raw account IDs never leave the engine.
- False positives exist (festivals, fees, emergencies) → human review, always.

Read [docs/ETHICS_AND_LEGAL.md](docs/ETHICS_AND_LEGAL.md) before using this
for anything beyond education and research.

## 🗺️ Roadmap

- [ ] CSV/JSON ingestion in Java core (Python already supports both)
- [ ] Graph visualisation of sender → mule → collector networks
- [ ] Trained classifier on synthetic mule/normal datasets, evaluated
      against the rules engine (precision/recall, not accuracy theatre)
- [ ] College awareness mode: quiz + "rent account = arrest" simulator
- [ ] Bank/college pilot design with consent + DPDP/RBI compliance review

## ⚠️ If someone offers you commission to route money

**Refuse. Report.** cybercrime.gov.in · helpline **1930** (India).
"Only forwarding" is still money laundering in the eyes of the law.

---

Built by [Gowtham Kumar Pittu](https://github.com/Gowthamkumar09) ·
B.Tech CSE (AI & ML) · Built using multiple AI tools — orchestrated,
reviewed and shipped by me. MIT License.
