package com.iscan.core.storage

import com.iscan.core.model.ImageQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageSizeTest {
    @Test
    fun keepsAnImageThatAlreadyFits() {
        assertEquals(ImageSize(3_000, 2_000), ImageSize(3_000, 2_000).fitIn(3_000))
    }

    @Test
    fun reducesTheLongestSideAndKeepsProportions() {
        assertEquals(ImageSize(3_000, 2_250), ImageSize(4_000, 3_000).fitIn(3_000))
        assertEquals(ImageSize(2_250, 3_000), ImageSize(3_000, 4_000).fitIn(3_000))
        assertEquals(ImageSize(400, 1), ImageSize(10_000, 2).fitIn(400))
    }

    @Test
    fun decodesAtLeastTheTargetSize() {
        assertEquals(8, ImageSize(4_000, 3_000).sampleSizeFor(ImageSize(400, 300)))
        assertEquals(1, ImageSize(4_000, 3_000).sampleSizeFor(ImageSize(3_000, 2_250)))
    }

    @Test
    fun limitsTheNumberOfDecodedPixels() {
        assertEquals(1, ImageSize(4_000, 3_000).sampleSizeFor(ImageConfig.MAX_DECODED_PIXELS))
        assertEquals(2, ImageSize(8_160, 6_120).sampleSizeFor(ImageConfig.MAX_DECODED_PIXELS))
    }

    @Test
    fun aLargePhotoKeepsMoreThanAnyReduction() {
        assertEquals(ImageSize(4_000, 3_000), ImageSize(4_000, 3_000).fitInPixels(ImageConfig.MAX_DECODED_PIXELS))
        assertEquals(ImageSize(4_898, 3_265), ImageSize(5_472, 3_648).fitInPixels(ImageConfig.MAX_DECODED_PIXELS))
    }

    @Test
    fun qualitiesFollowTheSpecification() {
        assertEquals(ImageConfig.Reduction(2_000, 75), ImageConfig.reductionFor(ImageQuality.LIGHT))
        assertEquals(ImageConfig.Reduction(3_000, 85), ImageConfig.reductionFor(ImageQuality.STANDARD))
        assertNull(ImageConfig.reductionFor(ImageQuality.MAXIMUM))
        assertEquals(400, ImageConfig.THUMBNAIL_SIDE_PX)
    }
}
