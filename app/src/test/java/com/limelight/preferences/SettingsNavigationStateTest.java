package com.limelight.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SettingsNavigationStateTest {
    @Test
    public void featuredPageHasNoSelectedSection() {
        SettingsNavigationState state = new SettingsNavigationState();
        assertFalse(state.hasSelectedSection());
        state.selectSection("video");
        assertTrue(state.hasSelectedSection());
        assertEquals("video", state.getSelectedSectionId());
        state.selectFeatured();
        assertFalse(state.hasSelectedSection());
    }

    @Test
    public void switchingSectionsReplacesTheSelectedDestination() {
        SettingsNavigationState state = new SettingsNavigationState();
        state.selectSection("video");
        state.selectSection("audio");
        assertEquals("audio", state.getSelectedSectionId());
        state.selectFeatured();
        assertFalse(state.hasSelectedSection());
    }
}
