package com.limelight.preferences;

import java.util.Objects;

/** Persist the destination by section ID. Each Compose pane saves its own scroll state. */
final class SettingsNavigationState {
    private String selectedSectionId;

    String getSelectedSectionId() {
        return selectedSectionId;
    }

    boolean hasSelectedSection() {
        return selectedSectionId != null;
    }

    void selectSection(String sectionId) {
        selectedSectionId = Objects.requireNonNull(
                sectionId,
                "sectionId");
    }

    void selectFeatured() {
        selectedSectionId = null;
    }

}
