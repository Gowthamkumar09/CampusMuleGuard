package com.campusmuleguard;

import com.campusmuleguard.engine.RiskEngine;
import com.campusmuleguard.model.RiskAssessment;
import com.campusmuleguard.model.Transaction;
import com.campusmuleguard.model.Transaction.Direction;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Zero-dependency test runner: `java -cp out com.campusmuleguard.RiskEngineTest`.
 *  Exits non-zero on any failure so CI catches regressions. */
public final class RiskEngineTest {
    static int passed = 0, failed = 0;
    static void check(String name, boolean cond) {
        if (cond) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        RiskEngine e = new RiskEngine();
        RiskAssessment normal = e.assess("student-normal", DemoData.normalStudent(), null);
        RiskAssessment mule = e.assess("student-mule", DemoData.muleAccount(), DemoData.muleLastActivity());
        check("normal student is GREEN", normal.level() == RiskAssessment.Level.GREEN);
        check("normal score < 40", normal.score() < 40);
        check("mule is RED", mule.level() == RiskAssessment.Level.RED);
        check("mule score >= 70", mule.score() >= 70);
        check("score capped at 100", mule.score() <= 100);
        check("incoming burst detected", mule.signals().stream().anyMatch(s -> s.code().equals("INCOMING_BURST")));
        check("split chain detected", mule.signals().stream().anyMatch(s -> s.code().equals("SPLIT_OUTGOING_CHAIN")));
        check("pass-through detected", mule.signals().stream().anyMatch(s -> s.code().equals("RAPID_PASS_THROUGH")));
        check("many senders detected", mule.signals().stream().anyMatch(s -> s.code().equals("MANY_NEW_SENDERS")));
        check("empty account is GREEN 0", e.assess("x", java.util.List.of(), null).score() == 0);
        // Stress regressions: boundaries, duplicates, slow pass-through.
        Instant base = Instant.parse("2026-12-21T04:30:00Z"); // 10:00 IST
        List<Transaction> nineteen = new ArrayList<>();
        for (int i = 0; i < 19; i++)
            nineteen.add(new Transaction("b" + i, "x", "s" + i, Direction.IN, 123,
                    base.plusSeconds(i * 60L), 0));
        check("19 incoming is not a burst", e.assess("x", nineteen, null).signals().stream()
                .noneMatch(s -> s.code().equals("INCOMING_BURST")));
        List<Transaction> span60 = new ArrayList<>();
        for (int i = 0; i < 20; i++) // 20th lands exactly at +60:00, not under 60
            span60.add(new Transaction("c" + i, "x", "s" + i, Direction.IN, 123,
                    base.plusSeconds(Math.round(3600.0 * i / 19)), 0));
        check("60-minute span is not under 60", e.assess("x", span60, null).signals().stream()
                .noneMatch(s -> s.code().equals("INCOMING_BURST")));
        List<Transaction> dupes = new ArrayList<>();
        for (int i = 0; i < 24; i++)
            dupes.add(new Transaction("same-id", "x", "s", Direction.IN, 5000, base, 0));
        check("duplicate ids counted once", e.assess("x", dupes, null).signals().stream()
                .noneMatch(s -> s.code().equals("INCOMING_BURST")));
        List<Transaction> slow = List.of(
                new Transaction("d1", "x", "a", Direction.IN, 10000, base, 10000),
                new Transaction("d2", "x", "b", Direction.OUT, 9500,
                        base.plusSeconds(365L * 24 * 3600), 500));
        check("year-later out is not rapid pass-through", e.assess("x", slow, null).signals().stream()
                .noneMatch(s -> s.code().equals("RAPID_PASS_THROUGH")));
        boolean rejected = false;
        try { new Transaction("d3", "x", "a", Direction.IN, 10_000_001L, base, 0); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check("huge amount rejected", rejected);
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
