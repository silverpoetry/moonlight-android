package com.limelight.computers;

import java.util.Objects;

/** Filters stale loss callbacks and repeated capability reports for one default network. */
final class DefaultNetworkState<T> {
    private T current;
    private boolean validated;

    synchronized boolean available(T network) {
        if (Objects.equals(current, network)) return false;
        current = Objects.requireNonNull(network);
        validated = false;
        return true;
    }

    synchronized boolean validationChanged(T network, boolean value) {
        if (!Objects.equals(current, network) || validated == value) return false;
        validated = value;
        return value;
    }

    synchronized boolean lost(T network) {
        if (!Objects.equals(current, network)) return false;
        current = null;
        validated = false;
        return true;
    }
}
