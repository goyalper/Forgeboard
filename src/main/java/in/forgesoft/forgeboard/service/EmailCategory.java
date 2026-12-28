package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.AppUser;

import java.util.Arrays;
import java.util.TreeSet;
import java.util.Set;

/** Activity emails a person can turn off. Security and account emails are always sent. */
public enum EmailCategory {
    ASSIGNED, COMMENTS, UPDATES, REMINDERS;

    public boolean mutedBy(AppUser user) {
        return muted(user).contains(name());
    }

    public void setMuted(AppUser user, boolean mute) {
        Set<String> muted = muted(user);
        if (mute) muted.add(name());
        else muted.remove(name());
        user.setMutedEmails(muted.isEmpty() ? null : String.join(",", muted));
    }

    private static Set<String> muted(AppUser user) {
        String stored = user.getMutedEmails();
        return stored == null || stored.isEmpty() ? new TreeSet<>() : new TreeSet<>(Arrays.asList(stored.split(",")));
    }
}
