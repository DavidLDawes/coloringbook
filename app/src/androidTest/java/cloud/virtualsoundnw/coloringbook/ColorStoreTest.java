package cloud.virtualsoundnw.coloringbook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** Saved colors come back in area order, and are reset only when the picture's file changes. */
@RunWith(AndroidJUnit4.class)
public class ColorStoreTest {

    // Keys no real book uses, so the test leaves people's colors alone.
    private static final String PICTURE = "test-book/picture.svg";
    private static final String OTHER = "test-book/other.svg";
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);
    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final int BLUE = 0xFF0000FF;

    private ColorStore store;

    @Before
    public void setUp() {
        store = ColorStore.get(InstrumentationRegistry.getInstrumentation().getTargetContext());
        tearDown();
    }

    @After
    public void tearDown() {
        store.forget(PICTURE);
        store.forget(OTHER);
    }

    @Test
    public void newPictureHasNoColors() {
        assertTrue(store.load(PICTURE, HASH_A).isEmpty());
    }

    @Test
    public void colorsComeBackInAreaOrder() {
        store.saveFrom(PICTURE, 0, List.of(RED, GREEN, BLUE));
        assertEquals(List.of(RED, GREEN, BLUE), store.load(PICTURE, null));
    }

    @Test
    public void saveReplacesOneArea() {
        store.saveFrom(PICTURE, 0, List.of(RED, GREEN, BLUE));
        store.save(PICTURE, 1, BLUE);
        assertEquals(List.of(RED, BLUE, BLUE), store.load(PICTURE, null));
    }

    @Test
    public void laterAreasAppend() {
        store.saveFrom(PICTURE, 0, List.of(RED));
        store.saveFrom(PICTURE, 1, List.of(GREEN, BLUE));
        assertEquals(List.of(RED, GREEN, BLUE), store.load(PICTURE, null));
    }

    @Test
    public void stopsAtTheFirstUnsavedArea() {
        store.saveFrom(PICTURE, 0, List.of(RED));
        store.save(PICTURE, 2, BLUE);
        assertEquals(List.of(RED), store.load(PICTURE, null));
    }

    @Test
    public void sameFileKeepsColors() {
        store.load(PICTURE, HASH_A);
        store.saveFrom(PICTURE, 0, List.of(RED, GREEN));
        assertEquals(List.of(RED, GREEN), store.load(PICTURE, HASH_A));
    }

    @Test
    public void changedFileStartsOver() {
        store.load(PICTURE, HASH_A);
        store.saveFrom(PICTURE, 0, List.of(RED, GREEN));
        assertTrue(store.load(PICTURE, HASH_B).isEmpty());
        // ...and the new file's colors are then kept.
        store.saveFrom(PICTURE, 0, List.of(BLUE));
        assertEquals(List.of(BLUE), store.load(PICTURE, HASH_B));
    }

    @Test
    public void unknownHashChangesNothing() {
        store.load(PICTURE, HASH_A);
        store.saveFrom(PICTURE, 0, List.of(RED));
        assertEquals(List.of(RED), store.load(PICTURE, null));
        assertEquals(List.of(RED), store.load(PICTURE, HASH_A));
    }

    @Test
    public void picturesAreSeparate() {
        store.saveFrom(PICTURE, 0, List.of(RED));
        store.saveFrom(OTHER, 0, List.of(GREEN));
        assertEquals(List.of(RED), store.load(PICTURE, null));
        assertEquals(List.of(GREEN), store.load(OTHER, null));
    }
}
