import json, sys, tempfile, time, unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from campusmuleguard_security import Txn, analyse, load_transactions, pseudonymise, validate_row

DATA = Path(__file__).resolve().parents[2] / "data"
BASE = datetime(2026, 12, 21, 10, 0, tzinfo=timezone.utc)  # 15:30 IST, not night

def txn(i=0, direction="IN", amount=123, cp=None, minutes=0, account="a1", balance=0):
    return Txn(account, cp or f"s{i}", direction, amount,
               BASE + timedelta(minutes=minutes), balance)

def codes(result):
    return {s["code"] for s in result["signals"]}

ROW = {"account": "a", "counterparty": "b", "direction": "IN", "amount": 5000,
       "timestamp": "2026-12-21T00:00:00Z", "balance_after": 0}

class TestCampusMuleGuard(unittest.TestCase):
    def test_mule_is_red(self):
        r = analyse(load_transactions(DATA / "mule_transactions.json"))
        self.assertEqual(r["level"], "RED"); self.assertGreaterEqual(r["score"], 70)
        self.assertEqual(r["score"], 100)
    def test_normal_is_green(self):
        r = analyse(load_transactions(DATA / "normal_transactions.json"))
        self.assertEqual(r["level"], "GREEN"); self.assertEqual(r["score"], 0)
    def test_pseudonym_hides_raw_id(self):
        self.assertNotIn("student", pseudonymise("student-mule", "salt"))
    def test_rejects_bad_direction(self):
        with self.assertRaises(ValueError):
            validate_row({**ROW, "direction": "SIDEWAYS"})
    def test_rejects_negative_amount(self):
        with self.assertRaises(ValueError):
            validate_row({**ROW, "amount": -5})

class TestBoundaries(unittest.TestCase):
    def test_incoming_count_19_20_21(self):
        for n, fires in [(19, False), (20, True), (21, True)]:
            r = analyse([txn(i, minutes=i) for i in range(n)])
            self.assertEqual("INCOMING_BURST" in codes(r), fires, n)
    def test_burst_span_59_60_61_minutes(self):
        # 20th transfer at exactly 60:00 is NOT "under 60 minutes"
        for span, fires in [(59, True), (60, False), (61, False)]:
            r = analyse([txn(i, minutes=span * i / 19) for i in range(20)])
            self.assertEqual("INCOMING_BURST" in codes(r), fires, span)
    def test_split_band_edges(self):
        for amount, fires in [(3999, False), (4000, True), (6000, True), (6001, False)]:
            r = analyse([txn(i, "OUT", amount, minutes=i) for i in range(3)])
            self.assertEqual("SPLIT_OUTGOING_CHAIN" in codes(r), fires, amount)
    def test_split_needs_three_and_one_hour(self):
        self.assertNotIn("SPLIT_OUTGOING_CHAIN",
                         codes(analyse([txn(i, "OUT", 5000, minutes=i) for i in range(2)])))
        spread = [txn(i, "OUT", 5000, minutes=i * 525_600) for i in range(3)]  # years apart
        self.assertNotIn("SPLIT_OUTGOING_CHAIN", codes(analyse(spread)))
    def test_passthrough_must_be_rapid(self):
        slow = [txn(0, "IN", 10_000), txn(1, "OUT", 9_500, minutes=525_600)]
        self.assertNotIn("RAPID_PASS_THROUGH", codes(analyse(slow)))
        fast = [txn(0, "IN", 10_000), txn(1, "OUT", 9_700, minutes=30)]
        r = analyse(fast)
        self.assertIn("RAPID_PASS_THROUGH", codes(r))
        self.assertIn("COMMISSION_CUT", codes(r))  # retained 3%
    def test_round_amounts_need_sample(self):
        self.assertNotIn("ROUND_AMOUNTS", codes(analyse([txn(0, amount=5000)])))

class TestEdgeCases(unittest.TestCase):
    def test_empty(self):
        r = analyse([])
        self.assertEqual((r["score"], r["level"]), (0, "GREEN"))
    def test_exact_duplicates_counted_once(self):
        r = analyse([txn(0, amount=5000)] * 24)
        self.assertNotIn("INCOMING_BURST", codes(r))
    def test_mixed_accounts_rejected_and_selectable(self):
        mixed = [txn(i, minutes=i, account="victim" if i == 0 else "other") for i in range(24)]
        with self.assertRaises(ValueError):
            analyse(mixed)
        self.assertEqual(analyse(mixed, account="victim")["score"], 0)
    def test_out_of_order_same_result(self):
        txns = [txn(i, minutes=i * 2) for i in range(24)]
        self.assertEqual(analyse(txns)["score"], analyse(txns[::-1])["score"])
    def test_strict_amounts(self):
        for bad in [True, 5000.9, "5_000", None, 0, -1, 10_000_001, float("nan")]:
            with self.assertRaises(ValueError, msg=repr(bad)):
                validate_row({**ROW, "amount": bad})
        self.assertEqual(validate_row({**ROW, "amount": "5000"}).amount, 5000)  # CSV
    def test_huge_balance_and_bad_timestamps(self):
        with self.assertRaises(ValueError):
            validate_row({**ROW, "balance_after": 10**30})
        for bad in ["2026-12-21", "2999-01-01T00:00:00Z", 12345, "not-a-date"]:
            with self.assertRaises(ValueError, msg=repr(bad)):
                validate_row({**ROW, "timestamp": bad})
    def test_unicode_identifier_accepted(self):
        self.assertEqual(validate_row({**ROW, "account": "विद्यार्थी-1"}).account, "विद्यार्थी-1")
    def test_load_rejects_non_list_json(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "x.json"; p.write_text(json.dumps({"a": 1}))
            with self.assertRaises(ValueError):
                load_transactions(p)
            p.write_text("42")
            with self.assertRaises(ValueError):
                load_transactions(p)

class TestStress(unittest.TestCase):
    def test_100k_transactions_fast(self):
        txns = [txn(i, minutes=i * 0.01, cp=f"s{i % 500}") for i in range(100_000)]
        start = time.perf_counter()
        r = analyse(txns)
        elapsed = time.perf_counter() - start
        self.assertIn("INCOMING_BURST", codes(r))
        self.assertLess(elapsed, 5.0, f"100k analyse took {elapsed:.2f}s")

if __name__ == "__main__":
    unittest.main()
