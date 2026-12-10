package cloud.virtualsoundnw.coloringbook;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GradientsTest {

    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int RED = 0xFFFF0000;
    private static final int[] SHADES = {BLACK, RED, WHITE};

    @Test
    public void endsAreTheFirstAndLastColors() {
        assertEquals(BLACK, Gradients.colorAt(SHADES, 0f));
        assertEquals(WHITE, Gradients.colorAt(SHADES, 1f));
    }

    @Test
    public void middleOfThreeIsTheMiddleColor() {
        assertEquals(RED, Gradients.colorAt(SHADES, 0.5f));
    }

    @Test
    public void blendsBetweenNeighbors() {
        assertEquals(0xFF800000, Gradients.colorAt(SHADES, 0.25f));  // halfway black to red
        assertEquals(0xFFFF8080, Gradients.colorAt(SHADES, 0.75f));  // halfway red to white
        assertEquals(0xFF808080, Gradients.colorAt(new int[]{BLACK, WHITE}, 0.5f));
    }

    @Test
    public void outOfRangeIsClamped() {
        assertEquals(BLACK, Gradients.colorAt(SHADES, -0.5f));
        assertEquals(WHITE, Gradients.colorAt(SHADES, 1.5f));
    }

    @Test
    public void ignoresTheColorsAlpha() {
        assertEquals(0xFF00FF00, Gradients.colorAt(new int[]{0x0000FF00, 0x0000FF00}, 0.3f));
    }
}
