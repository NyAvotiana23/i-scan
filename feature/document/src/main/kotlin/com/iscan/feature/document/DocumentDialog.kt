package com.iscan.feature.document

import java.io.Serializable

/** Question asked over the document. [partId] is only set for those about a face or page. */
internal data class DocumentDialog(
    val kind: Kind,
    val partId: Long? = null,
) : Serializable {
    enum class Kind { MOVE, DELETE, DELETE_PART }

    private companion object {
        const val serialVersionUID = 1L
    }
}
