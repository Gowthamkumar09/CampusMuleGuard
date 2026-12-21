package com.campusmuleguard;

import com.campusmuleguard.model.Transaction;
import com.campusmuleguard.model.Transaction.Direction;
import java.time.*;
import java.util.*;

/** Synthetic demo data ONLY. No real account, person, or bank data anywhere in this repo. */
public final class DemoData {
    private DemoData() {}
    static final Instant T0 = Instant.parse("2026-12-21T20:30:00Z"); // 02:00 IST next day

    /** Normal student: pocket money in, canteen/hostel spends out. */
    public static List<Transaction> normalStudent() {
        List<Transaction> t = new ArrayList<>();
        Instant base = Instant.parse("2026-12-21T04:30:00Z"); // 10:00 IST
        t.add(new Transaction("n1","student-normal","parent",Direction.IN,8000,base,9200));
        t.add(new Transaction("n2","student-normal","canteen",Direction.OUT,180,base.plusSeconds(3600),9020));
        t.add(new Transaction("n3","student-normal","bookstore",Direction.OUT,649,base.plusSeconds(7200),8371));
        t.add(new Transaction("n4","student-normal","friend",Direction.IN,500,base.plusSeconds(9000),8871));
        t.add(new Transaction("n5","student-normal","bus-pass",Direction.OUT,450,base.plusSeconds(14400),8421));
        return t;
    }

    /** Mule pattern: 24 incoming in <1h from 20 senders, Rs.5,000 split chain out, ~97% pass-through. */
    public static List<Transaction> muleAccount() {
        List<Transaction> t = new ArrayList<>();
        long balance = 400;
        for (int i = 0; i < 24; i++) {
            balance += 5000;
            t.add(new Transaction("m-in-"+i,"student-mule","sender-"+(i%20),Direction.IN,5000,
                    T0.plusSeconds(i*120L),balance));
        }
        for (int i = 0; i < 23; i++) {
            balance -= 5000;
            t.add(new Transaction("m-out-"+i,"student-mule","collector",Direction.OUT,5000,
                    T0.plusSeconds(3000+i*60L),balance));
        }
        return t;
    }
    public static Instant muleLastActivity() { return T0.minus(Duration.ofDays(45)); }
}
