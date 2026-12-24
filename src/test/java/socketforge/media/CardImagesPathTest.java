package socketforge.media;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CardImagesPathTest {
    @Test
    void aTokensPictureStaysInItsFolder() {
        Path root = Path.of("tokens").toAbsolutePath();
        assertEquals(root.resolve("M19").resolve("beast.jpg"), CardImages.inside(root.toString(), "M19/beast.jpg"));
        assertNull(CardImages.inside(root.toString(), "../../secret.jpg"));
        assertNull(CardImages.inside(root.toString(), "M19/../../secret.jpg"));
        assertNull(CardImages.inside(root.toString(), "bad\0name.jpg"));
    }
}
