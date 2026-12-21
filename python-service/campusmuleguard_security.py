"""CampusMuleGuard Python security + analysis service.

Why Python here: input validation, pseudonymisation, statistical anomaly
checks and evidence-report generation are fast to audit and extend in Python,
while the Java core owns the deterministic detection rules. Stdlib only -
zero third-party dependencies means zero supply-chain surface for v1.

Stress-hardened 2026-12-21: O(n log n) rolling windows (was O(n^2): 10k
incoming took ~28s), exact-duplicate removal, mixed-account rejection,
strict integer parsing (bool/float/underscore strings rejected), file-size
and row caps enforced before parsing, time-bounded split/pass-through/
sender signals so year-old activity cannot combine into a false alert.
"""
from __future__ import annotations
import csv, hashlib, json, re, statistics, sys
from collections import Counter, deque
from dataclasses import dataclass
from datetime import datetime, timezone, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

MAX_ROWS = 100_000
MAX_FILE_BYTES = 25 * 1024 * 1024
MAX_AMOUNT_INR = 10_000_000
MAX_BALANCE_INR = 1_000_000_000_000
BURST_WINDOW = timedelta(minutes=60)      # strictly less than 60 minutes
RAPID_WINDOW = timedelta(hours=24)
# IDs: 1-64 chars, no whitespace/control/path separators. \w alone rejects
# Indic vowel signs (combining marks), so validate by exclusion instead.
_ID_RE = re.compile(r"^[^\s\x00-\x1f\x7f/\\]{1,64}$")
_INT_RE = re.compile(r"^[0-9]+$")
IST = ZoneInfo("Asia/Kolkata")

@dataclass(frozen=True)
class Txn:
    account: str; counterparty: str; direction: str
    amount: int; ts: datetime; balance_after: int

def pseudonymise(identifier: str, salt: str) -> str:
    """One-way pseudonym. Reports never carry raw account identifiers."""
    return "acct_" + hashlib.sha256((salt + "\0" + identifier).encode()).hexdigest()[:12]

def _strict_int(value, field: str) -> int:
    """Whole rupees only. Reject bool (True==1), floats (5000.9 truncated
    silently before), and Python-literal strings like '5_000'."""
    if isinstance(value, bool):
        raise ValueError(f"{field} must be a whole number")
    if isinstance(value, int):
        return value
    if isinstance(value, str) and _INT_RE.match(value.strip()):
        return int(value.strip())
    raise ValueError(f"{field} must be a whole number")

def validate_row(row: dict) -> Txn:
    """Strict validation: reject anything malformed instead of guessing.
    Guessing on financial data is how innocent people get flagged."""
    if not isinstance(row, dict):
        raise ValueError("each transaction must be an object")
    for field in ("account", "counterparty", "direction", "amount", "timestamp", "balance_after"):
        if field not in row:
            raise ValueError(f"missing field: {field}")
    for field in ("account", "counterparty"):
        if not isinstance(row[field], str) or not _ID_RE.match(row[field]):
            raise ValueError(f"invalid {field} format")
    if row["direction"] not in ("IN", "OUT"):
        raise ValueError("direction must be IN or OUT")
    amount = _strict_int(row["amount"], "amount")
    balance = _strict_int(row["balance_after"], "balance_after")
    if not (0 < amount <= MAX_AMOUNT_INR):
        raise ValueError("amount out of allowed range")
    if not (0 <= balance <= MAX_BALANCE_INR):
        raise ValueError("balance out of allowed range")
    raw_ts = row["timestamp"]
    if not isinstance(raw_ts, str) or "T" not in raw_ts:
        raise ValueError("timestamp must be ISO-8601 with time, e.g. 2026-12-21T10:00:00Z")
    try:
        ts = datetime.fromisoformat(raw_ts[:-1] + "+00:00" if raw_ts.endswith("Z") else raw_ts)
    except ValueError:
        raise ValueError("timestamp must be ISO-8601 with time") from None
    if ts.tzinfo is None:
        ts = ts.replace(tzinfo=timezone.utc)
    if not (2000 <= ts.year <= 2100):
        raise ValueError("timestamp year out of sane range")
    return Txn(row["account"], row["counterparty"], row["direction"], amount, ts, balance)

def load_transactions(path: str | Path) -> list[Txn]:
    p = Path(path)
    if p.stat().st_size > MAX_FILE_BYTES:
        raise ValueError(f"file too large (>{MAX_FILE_BYTES} bytes)")
    suffix = p.suffix.lower()
    if suffix == ".json":
        rows = json.loads(p.read_text(encoding="utf-8"))
        if not isinstance(rows, list):
            raise ValueError("JSON input must be a list of transaction objects")
    elif suffix == ".csv":
        rows = []
        with p.open(newline="", encoding="utf-8") as f:
            for row in csv.DictReader(f):
                rows.append(row)
                if len(rows) > MAX_ROWS:
                    raise ValueError(f"too many rows (>{MAX_ROWS})")
    else:
        raise ValueError("only .json or .csv input is accepted")
    if len(rows) > MAX_ROWS:
        raise ValueError(f"too many rows (>{MAX_ROWS})")
    return [validate_row(r) for r in rows]

def anomaly_zscore(amounts: list[int]) -> float:
    """ML-ish statistical layer: how extreme is the largest amount vs history.
    Complements rules; never overrides them."""
    if len(amounts) < 5:
        return 0.0
    mean, sd = statistics.mean(amounts), statistics.pstdev(amounts)
    return 0.0 if sd == 0 else (max(amounts) - mean) / sd

def _max_in_window(sorted_ts: list[datetime], window: timedelta) -> int:
    """Largest count in any [t, t+window) span. Two pointers: O(n)."""
    best = left = 0
    for right, ts in enumerate(sorted_ts):
        while ts - sorted_ts[left] >= window:
            left += 1
        best = max(best, right - left + 1)
    return best

def _max_distinct_in_window(ins: list[Txn], window: timedelta) -> int:
    counts: Counter = Counter(); queue: deque = deque(); best = 0
    for t in ins:
        queue.append(t); counts[t.counterparty] += 1
        while t.ts - queue[0].ts >= window:
            old = queue.popleft(); counts[old.counterparty] -= 1
            if counts[old.counterparty] == 0:
                del counts[old.counterparty]
        best = max(best, len(counts))
    return best

def analyse(txns: list[Txn], salt: str = "campusmuleguard-demo",
            account: str | None = None,
            last_activity_before_window: datetime | None = None) -> dict:
    """Mirror of the Java scoring rules. One account per analysis: mixing
    accounts silently aggregated strangers into one score before, so it is
    now rejected unless `account` selects one (as the Java engine does)."""
    accounts = {t.account for t in txns}
    if account is not None:
        txns = [t for t in txns if t.account == account]
    elif len(accounts) > 1:
        raise ValueError("mixed accounts: pass account= to analyse one account")
    txns = sorted(set(txns), key=lambda t: t.ts)  # exact duplicates counted once
    ins = [t for t in txns if t.direction == "IN"]
    outs = [t for t in txns if t.direction == "OUT"]
    signals = []
    max_window = _max_in_window([t.ts for t in ins], BURST_WINDOW)
    if max_window >= 20:
        signals.append(("INCOMING_BURST", "Watcher", 30,
                        f"{max_window} incoming in under 60 minutes"))
    night = sum(1 for t in txns if 1 <= t.ts.astimezone(IST).hour < 4)
    if night >= 5:
        signals.append(("NIGHT_BURST", "Watcher", 5,
                        f"{night} transfers between 01:00-04:00 IST"))
    split_ts = [t.ts for t in outs if 4000 <= t.amount <= 6000]
    split = _max_in_window(split_ts, BURST_WINDOW)
    if split >= 3:
        signals.append(("SPLIT_OUTGOING_CHAIN", "Pattern", 25,
                        f"{split} outgoing in Rs.4,000-6,000 split band within 60 minutes"))
    total_in = sum(t.amount for t in ins)
    rapid_out = 0
    if ins:
        first_in, deadline = ins[0].ts, ins[-1].ts + RAPID_WINDOW
        rapid_out = sum(t.amount for t in outs if first_in <= t.ts <= deadline)
    if total_in and rapid_out >= 0.90 * total_in:
        signals.append(("RAPID_PASS_THROUGH", "Pattern", 25,
                        f"Rs.{rapid_out} of Rs.{total_in} sent out within 24h of receipt"))
        retained = (total_in - rapid_out) / total_in
        if 0.02 <= retained <= 0.05:
            signals.append(("COMMISSION_CUT", "Pattern", 5,
                            f"Retained {retained * 100:.1f}% - consistent with a mule commission cut"))
    senders = _max_distinct_in_window(ins, RAPID_WINDOW)
    if senders >= 15:
        signals.append(("MANY_NEW_SENDERS", "Graph", 10,
                        f"{senders} distinct senders within 24h"))
    if len(txns) >= 5 and sum(1 for t in txns if t.amount % 1000 == 0) / len(txns) >= 0.70:
        signals.append(("ROUND_AMOUNTS", "Pattern", 10, ">=70% exact round thousands"))
    volume = sum(t.amount for t in txns)
    if txns and last_activity_before_window is not None:
        dormant_days = (txns[0].ts - last_activity_before_window).days
        if dormant_days >= 30 and volume >= 100_000:
            signals.append(("DORMANT_AWAKENING", "Risk", 5,
                            f"Dormant {dormant_days} days, then Rs.{volume} volume"))
    if txns and volume >= 100_000 and txns[-1].balance_after <= 1000:
        signals.append(("BALANCE_PASS_THROUGH", "Risk", 5,
                        f"Rs.{volume} moved, closing balance only Rs.{txns[-1].balance_after}"))
    score = min(100, sum(s[2] for s in signals))
    level = "RED" if score >= 70 else "YELLOW" if score >= 40 else "GREEN"
    acct = pseudonymise(txns[0].account, salt) if txns else "acct_none"
    return {"account": acct, "score": score, "level": level,
            "signals": [{"code": c, "agent": a, "points": p, "evidence": e} for c, a, p, e in signals],
            "anomaly_zscore": round(anomaly_zscore([t.amount for t in txns]), 2),
            "recommendation": "Human/bank review only. Never auto-block."}

def render_report(result: dict) -> str:
    lines = ["# CampusMuleGuard Evidence Report", "",
             f"- Account (pseudonymised): `{result['account']}`",
             f"- Risk score: **{result['score']}/100**  Level: **{result['level']}**",
             f"- Amount anomaly z-score: {result['anomaly_zscore']}", "", "## Signals"]
    lines += [f"- [{s['agent']}] {s['code']} (+{s['points']}): {s['evidence']}" for s in result["signals"]] or ["- none"]
    lines += ["", f"**Action:** {result['recommendation']}"]
    return "\n".join(lines) + "\n"

if __name__ == "__main__":
    if len(sys.argv) != 2:
        print("usage: python3 campusmuleguard_security.py <transactions.json|csv>"); raise SystemExit(2)
    try:
        print(render_report(analyse(load_transactions(sys.argv[1]))))
    except (ValueError, OSError) as e:
        print(f"error: {e}", file=sys.stderr); raise SystemExit(1)
