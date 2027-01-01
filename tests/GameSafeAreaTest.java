package com.gamerunner.ui;

import com.gamerunner.ui.GameSafeArea.Edges;
import com.gamerunner.ui.GameSafeArea.Placement;

public final class GameSafeAreaTest {
    private static final Edges ZERO = new Edges(0,0,0,0);
    private static Edges e(int l,int t,int r,int b) { return new Edges(l,t,r,b); }
    private static void check(Edges actual, Edges expected) {
        if (actual.left != expected.left || actual.top != expected.top ||
            actual.right != expected.right || actual.bottom != expected.bottom)
            throw new AssertionError("Unexpected safe area: " + actual.left + "," + actual.top + "," +
                actual.right + "," + actual.bottom);
    }
    public static void main(String[] args) {
        Edges bars = e(0,40,0,24);
        // Persistent call/status bar, even if Android reports it hidden during a transition.
        Placement normal = GameSafeArea.calculate(false,bars,e(0,54,0,24),ZERO,ZERO,ZERO);
        check(normal.root,e(0,54,0,24)); check(normal.overlay,ZERO);
        check(GameSafeArea.calculate(false,bars,ZERO,ZERO,ZERO,ZERO).root,bars);
        // Immersive game retains the viewport, but both overlay controls move below transient bars.
        Placement immersive = GameSafeArea.calculate(true,bars,ZERO,ZERO,ZERO,ZERO);
        check(immersive.root,ZERO); check(immersive.overlay,bars);
        // Landscape side cutout and navigation bar, without counting root padding twice.
        Placement landscape = GameSafeArea.calculate(true,e(0,26,48,0),ZERO,e(32,0,0,0),ZERO,ZERO);
        check(landscape.root,e(32,0,0,0)); check(landscape.overlay,e(0,26,48,0));
        // On desktop/multi-window a caption bar remains visible; keyboard resizes the game.
        Placement keyboard = GameSafeArea.calculate(true,bars,ZERO,e(0,16,0,0),e(0,52,0,0),e(0,0,0,280));
        check(keyboard.root,e(0,52,0,280)); check(keyboard.overlay,ZERO);
        check(GameSafeArea.calculate(false,bars,ZERO,ZERO,ZERO,e(0,0,0,280)).root,e(0,40,0,280));
        // Reapplying after leaving fullscreen derives padding from the latest inputs, not past padding.
        check(GameSafeArea.calculate(false,bars,ZERO,ZERO,ZERO,ZERO).root,bars);
        System.out.println("PASS: visible/transient status bars, cutouts, rotation, caption, keyboard, fullscreen overlay insets and no double padding");
    }
}
