package com.liskovsoft.googlecommon.common.helpers;

import com.liskovsoft.mediaserviceinterfaces.oauth.Account;

/**
 * Neon Tokyo: what the OS edition asks of the engine that the Google TV app does not. Everything
 * here is off until the app turns it on, and the engine then works as upstream wrote it.
 */
public final class NeonEdition {
    /**
     * The OS edition: an action YouTube refuses (a like, a save, a subscribe) is an error its
     * caller hears of, and the followed channels' tabs carry their channels' ids.
     */
    public static volatile boolean os;

    /** Told when Google no longer takes an account's sign-in (null: nobody listens). */
    public static volatile OnSignInRefused onSignInRefused;

    public interface OnSignInRefused {
        void refused(Account account);
    }

    private NeonEdition() {
    }

    /** True for the error Google answers a sign-in with that was withdrawn or ran out. */
    public static boolean isRefused(Throwable e) {
        return e != null && e.getMessage() != null && e.getMessage().contains("invalid_grant");
    }
}
