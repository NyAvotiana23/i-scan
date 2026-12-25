package com.iscan.app

import android.graphics.Color

/** Papers of the screenshots, with invented content. */
internal object Samples {
    val CARD_FRONT =
        SamplePage(
            "Menuiserie Dupont",
            listOf("Portes, fenêtres, escaliers", "01 23 45 67 89", "contact@exemple.fr"),
        )
    val CARD_BACK =
        SamplePage("Devis gratuit", listOf("12 rue des Lilas", "69000 Lyon"), Color.rgb(23, 56, 74), Color.WHITE)
    val FLYER =
        SamplePage("Boulangerie Martin", listOf("Pain au levain", "Ouvert le dimanche"), Color.rgb(255, 222, 168))
    val EXHIBITORS =
        listOf("A12  Atelier du Bois", "A14  Cuisines Leroy", "B02  Toitures Bernard", "B07  Jardins Clairs")
}
