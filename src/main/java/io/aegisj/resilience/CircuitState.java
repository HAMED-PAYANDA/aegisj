package io.aegisj.resilience;

public enum CircuitState {
    CLOSED,
    OPEN,
    HALF_OPEN
}