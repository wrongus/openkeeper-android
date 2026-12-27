package toniarts.openkeeper.view;

import static org.junit.Assert.assertEquals;

import com.jme3.math.FastMath;
import org.junit.Test;

public class PortraitTest {

    private static float across(float fov, float aspect) {
        return FastMath.tan(fov * FastMath.DEG_TO_RAD / 2) * aspect;
    }

    @Test
    public void showsAsMuchFromSideToSideAsBeforeFromTopToBottom() {
        float aspect = 720 / 1560f;
        assertEquals(across(30, 1), across(Portrait.fov(30, 1, aspect), aspect), 1e-4f);
        assertEquals(across(45, 1) * Portrait.OLD_SCREEN, across(Portrait.fov(45, Portrait.OLD_SCREEN, aspect), aspect), 1e-4f);
    }

    @Test
    public void neverGetsNarrowerNorTooWide() {
        assertEquals(50, Portrait.fov(50, 1, 1.5f), 1e-4f);
        assertEquals(120, Portrait.fov(80, Portrait.OLD_SCREEN, 0.4f), 1e-3f);
    }
}
