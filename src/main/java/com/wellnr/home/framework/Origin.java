package com.wellnr.home.framework;

/**
 * Why a device reported a state.
 * <p>
 * The device layer only says whether a change was caused by a command sent through the digital twin. What an
 * {@link #EXTERNAL} change means (for example, a person's decision that the automation should respect) is up to
 * the business logic.
 */
public enum Origin {

    /**
     * The first state learned from the device: at startup or after the twin had no state yet. Not a change.
     */
    INITIAL,

    /**
     * The report confirms a command that was sent through this twin shortly before.
     */
    COMMANDED,

    /**
     * The state changed, and not because of a command sent through this twin: the button on the device, its own
     * web page, or another system.
     */
    EXTERNAL

}
