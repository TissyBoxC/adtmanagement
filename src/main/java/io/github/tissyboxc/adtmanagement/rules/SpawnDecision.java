package io.github.tissyboxc.adtmanagement.rules;

public enum SpawnDecision {
    ALLOW,
    DENY_RULE,
    DENY_SOURCE,
    DENY_MAX_PER_CHUNK,
    DENY_MAX_TOTAL;

    public boolean denied() {
        return this != ALLOW;
    }
}
