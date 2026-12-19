package com.studykeep.ui;

/** The colour themes. Same names as the CHECK on profiles.theme. Each has its own file in css/themes. */
public enum Theme {
    // pastel light themes
    LAVENDER("Lavender Dream", "lavender.css", false, "#F6F2FF", "#6D4FC2"),
    MINT("Mint Fresh", "mint.css", false, "#EFFAF5", "#1F7A5A"),
    PEACH("Peach Blush", "peach.css", false, "#FFF4EE", "#C2410C"),
    CANDY("Cotton Candy", "candy.css", false, "#FFF1F7", "#C2185B"),
    // dark themes for late-night use
    GRAPHITE("Graphite Blue", "graphite.css", true, "#111418", "#7AA2F7"),
    COCOA("Warm Cocoa", "cocoa.css", true, "#1C1714", "#E0A87A"),
    TEAL("Slate Teal", "teal.css", true, "#0F1B1E", "#5FD3C4"),
    MIDNIGHT("Midnight Scholar", "midnight.css", true, "#0F172A", "#818CF8");

    private final String label, file, swatchBg, swatchAccent;   // swatch colours paint the picker circle
    private final boolean dark;

    Theme(String label, String file, boolean dark, String swatchBg, String swatchAccent) {
        this.label = label; this.file = file; this.dark = dark;
        this.swatchBg = swatchBg; this.swatchAccent = swatchAccent;
    }

    public String getLabel() { return label; }
    public boolean isDark() { return dark; }
    public String getSwatchBg() { return swatchBg; }
    public String getSwatchAccent() { return swatchAccent; }
    public String stylesheet() { return "/com/studykeep/css/themes/" + file; }

    @Override public String toString() { return label; }

    public static Theme parse(String name) {
        try { return Theme.valueOf(name); } catch (IllegalArgumentException | NullPointerException e) { return LAVENDER; }
    }
}
