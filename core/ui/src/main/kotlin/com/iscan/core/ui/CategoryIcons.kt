package com.iscan.core.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.iscan.core.model.CategoryIcon

@get:DrawableRes
val CategoryIcon.drawable: Int
    get() =
        when (this) {
            CategoryIcon.CARD -> R.drawable.ui_contact_page
            CategoryIcon.FLYER -> R.drawable.ui_news
            CategoryIcon.BOOK -> R.drawable.ui_book
            CategoryIcon.DOCUMENT -> R.drawable.ui_description
            CategoryIcon.BROCHURE -> R.drawable.ui_map
            CategoryIcon.RECEIPT -> R.drawable.ui_receipt
            CategoryIcon.LETTER -> R.drawable.ui_mail
            CategoryIcon.PHOTO -> R.drawable.ui_image
            CategoryIcon.PLACE -> R.drawable.ui_location_on
            CategoryIcon.LABEL -> R.drawable.ui_label
        }

/** Read by TalkBack when choosing an icon. */
@get:StringRes
val CategoryIcon.label: Int
    get() =
        when (this) {
            CategoryIcon.CARD -> R.string.ui_icon_card
            CategoryIcon.FLYER -> R.string.ui_icon_flyer
            CategoryIcon.BOOK -> R.string.ui_icon_book
            CategoryIcon.DOCUMENT -> R.string.ui_icon_document
            CategoryIcon.BROCHURE -> R.string.ui_icon_brochure
            CategoryIcon.RECEIPT -> R.string.ui_icon_receipt
            CategoryIcon.LETTER -> R.string.ui_icon_letter
            CategoryIcon.PHOTO -> R.string.ui_icon_photo
            CategoryIcon.PLACE -> R.string.ui_icon_place
            CategoryIcon.LABEL -> R.string.ui_icon_label
        }
