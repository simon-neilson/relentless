package app.relentless.ownai;

import java.net.URI;

/**
 * Where one request goes: the person's provider, its address, their key and the model for the
 * request's tier (FR-OWN-02). Holds the key in memory for this call only; never logged or printed.
 *
 * @param key null when the provider needs none
 */
record Target(ProviderCatalogue.Provider provider, URI base, String key, String model, Abilities abilities) {

    URI resolve(String path) {
        String b = base.toString();
        return URI.create((b.endsWith("/") ? b.substring(0, b.length() - 1) : b) + path);
    }

    @Override
    public String toString() {
        return "Target[" + provider.id() + ", " + model + "]";
    }
}
