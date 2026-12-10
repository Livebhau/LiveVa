package com.herovilleger.liveva.api;

public interface LiveVaAddon {
    /**
     * Called when LiveVA initializes this addon.
     */
    void onInitializeLiveVa();

    /**
     * Returns the display name of this addon.
     */
    default String getAddonName() {
        return getClass().getSimpleName();
    }

    /**
     * Returns whether this addon is currently enabled.
     */
    default boolean isEnabled() {
        return true;
    }

    /**
     * Toggles this addon on/off. Returns the new state.
     */
    default boolean toggle() {
        return true;
    }
}
