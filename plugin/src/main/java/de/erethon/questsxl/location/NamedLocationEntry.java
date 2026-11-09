package de.erethon.questsxl.location;

import java.util.Optional;

/**
 * A known named-location ID. Referenced entries may exist before coordinates
 * have been captured in game or authored in locations.yml.
 */
public record NamedLocationEntry(String id, NamedLocation location) {

    public NamedLocationEntry {
        id = NamedLocation.requireValidId(id);
        if (location != null && !location.lookupKey().equals(NamedLocation.lookupKey(id))) {
            throw new IllegalArgumentException("Named location entry ID does not match its resolved location.");
        }
    }

    public boolean isSet() {
        return location != null;
    }

    public Optional<NamedLocation> resolved() {
        return Optional.ofNullable(location);
    }
}
