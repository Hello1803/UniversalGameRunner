package com.gamerunner.ui;

/** Window-inset math in physical pixels, independent of Android for regression tests. */
public final class GameSafeArea {
    private GameSafeArea() {}

    public static final class Edges {
        public final int left, top, right, bottom;
        public Edges(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
        public Edges max(Edges other) {
            return new Edges(Math.max(left, other.left), Math.max(top, other.top),
                Math.max(right, other.right), Math.max(bottom, other.bottom));
        }
        public Edges remainingAfter(Edges outer) {
            return new Edges(Math.max(0, left - outer.left), Math.max(0, top - outer.top),
                Math.max(0, right - outer.right), Math.max(0, bottom - outer.bottom));
        }
    }

    public static final class Placement {
        public final Edges root, overlay;
        private Placement(Edges root, Edges overlay) { this.root = root; this.overlay = overlay; }
    }

    public static Placement calculate(boolean fullscreen, Edges stableBars, Edges visibleBars,
                                      Edges cutout, Edges caption, Edges ime) {
        // Stable bars matter even when Android temporarily draws a transient bar as an overlay.
        Edges chrome = stableBars.max(visibleBars).max(cutout).max(caption);
        // Only the floating controls reserve hidden-bar space in fullscreen; the game stays immersive.
        Edges root = (fullscreen ? cutout.max(caption) : chrome).max(ime);
        return new Placement(root, fullscreen ? chrome.remainingAfter(root) : new Edges(0, 0, 0, 0));
    }
}
