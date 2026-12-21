package com.campusmuleguard.model;

import java.util.List;

public record RiskAssessment(String accountId, int score, Level level,
                             List<Signal> signals, String recommendation) {
    public enum Level { GREEN, YELLOW, RED }
    public record Signal(String code, String agent, int points, String evidence) {}
    public static Level levelFor(int score) {
        if (score >= 70) return Level.RED;
        if (score >= 40) return Level.YELLOW;
        return Level.GREEN;
    }
}
