package dev.securemessenger.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class AvatarOrientationTest {
    @Test
    fun exif_rotation_is_applied_before_avatar_upload() {
        val source = Bitmap.createBitmap(4, 6, Bitmap.Config.ARGB_8888)
        for (x in 0 until 4) {
            for (y in 0 until 6) source.setPixel(x, y, if (x < 2) Color.RED else Color.BLUE)
        }

        assertSame(source, applyExifOrientation(source, ExifInterface.ORIENTATION_NORMAL))
        val rotated = applyExifOrientation(source, ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(6, rotated.width)
        assertEquals(4, rotated.height)
        assertEquals(Color.RED, rotated.getPixel(0, 0))
        assertEquals(Color.BLUE, rotated.getPixel(0, 3))
        rotated.recycle()

        val upsideDown = applyExifOrientation(source, ExifInterface.ORIENTATION_ROTATE_180)
        assertEquals(Color.BLUE, upsideDown.getPixel(0, 0))
        upsideDown.recycle()

        val cropped = editAvatarCrop(source, 90, 0.5f, 1f, 0f)
        assertEquals(2, cropped.width)
        assertEquals(2, cropped.height)
        cropped.recycle()
        source.recycle()
    }
}
