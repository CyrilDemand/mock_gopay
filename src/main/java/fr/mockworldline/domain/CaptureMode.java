package fr.mockworldline.domain;

/** Règlement des captures (vente directe SALE et appels capture). */
public enum CaptureMode {
    /** CAPTURE_REQUESTED (91) puis CAPTURED (9) après le délai de capture, comme en préproduction. */
    ASYNC("Asynchrone : CAPTURE_REQUESTED puis CAPTURED"),
    /** CAPTURED (9) immédiatement. */
    IMMEDIATE("Immédiat : CAPTURED tout de suite");

    private final String label;

    CaptureMode(String label) { this.label = label; }

    public String getLabel() { return label; }
}
