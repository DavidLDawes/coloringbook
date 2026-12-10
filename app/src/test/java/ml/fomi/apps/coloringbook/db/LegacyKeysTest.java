package ml.fomi.apps.coloringbook.db;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

/** Which older keys a picture's saved colors may still be under. */
public class LegacyKeysTest {

    @Test
    public void classicPicturesHadFileNamesAndBeforeThatSlots() {
        assertEquals(List.of("Gerald_G_Beach_Trip_2.svg", "1"),
                SectorsDAO.legacyKeys("classic/Gerald_G_Beach_Trip_2.svg"));
        assertEquals(List.of("alien.svg", "2"), SectorsDAO.legacyKeys("classic/alien.svg"));
        assertEquals(List.of("ul.svg", "3"), SectorsDAO.legacyKeys("classic/ul.svg"));
        assertEquals(List.of("roller-skates-svgrepo-com.svg", "4"),
                SectorsDAO.legacyKeys("classic/roller-skates-svgrepo-com.svg"));
        assertEquals(List.of("skate-panda.svg", "5"), SectorsDAO.legacyKeys("classic/skate-panda.svg"));
    }

    @Test
    public void newClassicPictureHadOnlyItsFileName() {
        assertEquals(List.of("dog.svg"), SectorsDAO.legacyKeys("classic/dog.svg"));
    }

    @Test
    public void brushKeepsItsAssetNameAndSlot() {
        assertEquals(List.of("0"), SectorsDAO.legacyKeys("brush7.svg"));
    }

    @Test
    public void otherBooksHaveNoOlderKeys() {
        assertEquals(List.of(), SectorsDAO.legacyKeys("sample/house.svg"));
        // A same-named file in another book must not take the Classic picture's colors.
        assertEquals(List.of(), SectorsDAO.legacyKeys("jay-palmer/alien.svg"));
    }
}
