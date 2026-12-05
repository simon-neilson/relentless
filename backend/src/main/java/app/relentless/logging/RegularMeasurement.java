package app.relentless.logging;

import app.relentless.logging.EntriesApi.Entry;

/**
 * A measurement the user logs often, for a quick-entry chip on Log: its latest entry, and how
 * many times they logged it in the window.
 */
public record RegularMeasurement(Entry latest, int times) {}
