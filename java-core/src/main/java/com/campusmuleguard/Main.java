package com.campusmuleguard;

import com.campusmuleguard.engine.RiskEngine;
import com.campusmuleguard.model.RiskAssessment;

public final class Main {
    public static void main(String[] args) {
        RiskEngine engine = new RiskEngine();
        RiskAssessment normal = engine.assess("student-normal", DemoData.normalStudent(), null);
        RiskAssessment mule = engine.assess("student-mule", DemoData.muleAccount(), DemoData.muleLastActivity());
        System.out.println(engine.evidenceReport(normal));
        System.out.println(engine.evidenceReport(mule));
    }
}
