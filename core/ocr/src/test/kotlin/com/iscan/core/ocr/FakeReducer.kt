package com.iscan.core.ocr

import com.iscan.core.model.ImageQuality
import com.iscan.core.model.ImageStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import java.io.File
import java.lang.reflect.Proxy

/** The queue only reads and reduces images: any other call fails the test. */
private val unused =
    Proxy.newProxyInstance(ImageStore::class.java.classLoader, arrayOf(ImageStore::class.java)) { _, method, _ ->
        error("The queue must not call ${method.name}")
    } as ImageStore

/** Only reduces images; the one named `damaged` fails. */
internal class FakeReducer(
    private val events: MutableList<String>,
) : ImageStore by unused {
    override suspend fun reduce(
        name: String,
        quality: ImageQuality,
    ): Outcome<StoredImage, StorageError> {
        events += "reduce $name $quality"
        return if (name == "damaged") {
            Outcome.Failure(StorageError.UNREADABLE_IMAGE)
        } else {
            Outcome.Success(StoredImage(name, widthPx = 1, heightPx = 1))
        }
    }

    override fun imageFile(name: String) = File(name)
}
