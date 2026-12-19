package app.morphe.extension.instagram.patches.navigation.liquidglass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DirectThreadGlassTest {

    @Test
    public void glassCircleDrawableRendersAndTracksTheme() {
        DirectThreadGlass.GlassCircleDrawable circle = new DirectThreadGlass.GlassCircleDrawable(2f, true);
        assertTrue(circle.isDark());
        circle.setBounds(0, 0, 88, 88);

        Bitmap bitmap = Bitmap.createBitmap(88, 88, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        circle.draw(canvas);

        circle.setDark(false);
        assertFalse(circle.isDark());
        circle.draw(canvas);
        bitmap.recycle();
    }

    @Test
    public void glassPillDrawableRendersAndTracksTheme() {
        DirectThreadGlass.GlassPillDrawable pill = new DirectThreadGlass.GlassPillDrawable(2f, true);
        assertTrue(pill.isDark());
        pill.setBounds(0, 0, 600, 96);

        Bitmap bitmap = Bitmap.createBitmap(600, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        pill.draw(canvas);

        pill.setDark(false);
        assertFalse(pill.isDark());
        pill.draw(canvas);
        assertEquals(android.graphics.PixelFormat.TRANSLUCENT, pill.getOpacity());
        bitmap.recycle();
    }
}
