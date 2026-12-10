package cloud.virtualsoundnw.coloringbook;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PaletteTest {

    // Colors are just distinct numbers here.
    private static final int[] ROW = {1, 2, 3, 4, 5, 6, 7, 8};

    private static Palette fresh() {
        return new Palette(100, ROW);
    }

    @Test
    public void firstPickKeepsTheRestoredColor() {
        Palette p = fresh();
        p.pick(200);
        assertEquals(200, p.current());
        assertArrayEquals(new int[]{100, 1, 2, 3, 4, 5, 6, 7}, p.recent());
    }

    @Test
    public void draggingReplacesAnUnusedPick() {
        Palette p = fresh();
        p.pick(200);
        p.pick(201);
        p.pick(202);
        assertEquals(202, p.current());
        assertArrayEquals(new int[]{100, 1, 2, 3, 4, 5, 6, 7}, p.recent());
    }

    @Test
    public void aColorThatPaintedIsKept() {
        Palette p = fresh();
        p.pick(200);
        assertEquals(200, p.take());
        p.pick(300);
        assertArrayEquals(new int[]{200, 100, 1, 2, 3, 4, 5, 6}, p.recent());
    }

    @Test
    public void selectSwapsWithTheCurrentColor() {
        Palette p = fresh();
        p.select(2);  // color 3
        assertEquals(3, p.current());
        assertArrayEquals(new int[]{100, 1, 2, 4, 5, 6, 7, 8}, p.recent());
    }

    @Test
    public void aSelectedColorGoesBackToTheRowOnTheNextPick() {
        Palette p = fresh();
        p.pick(200);      // unused pick
        p.select(3);      // color 3; 200 goes into the row
        p.pick(300);      // 3 must not be lost
        assertEquals(300, p.current());
        assertArrayEquals(new int[]{3, 200, 100, 1, 2, 4, 5, 6}, p.recent());
    }

    @Test
    public void pickingTheCurrentColorChangesNothing() {
        Palette p = fresh();
        p.pick(100);
        assertEquals(100, p.current());
        assertArrayEquals(ROW, p.recent());
    }
}
