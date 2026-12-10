package app.shasha.tv.ui.screens.vod

import app.shasha.core.sports.Rivalry
import app.shasha.tv.R

/** The name of a famous fixture, as the hero and the slide tab show it. */
fun Rivalry.label(): Int = when (this) {
    Rivalry.EL_CLASICO -> R.string.riv_el_clasico
    Rivalry.MADRID_DERBY -> R.string.riv_madrid_derby
    Rivalry.SEVILLE_DERBY -> R.string.riv_seville_derby
    Rivalry.NORTH_LONDON_DERBY -> R.string.riv_north_london_derby
    Rivalry.MANCHESTER_DERBY -> R.string.riv_manchester_derby
    Rivalry.MERSEYSIDE_DERBY -> R.string.riv_merseyside_derby
    Rivalry.NORTH_WEST_DERBY -> R.string.riv_north_west_derby
    Rivalry.DER_KLASSIKER -> R.string.riv_der_klassiker
    Rivalry.REVIERDERBY -> R.string.riv_revierderby
    Rivalry.LE_CLASSIQUE -> R.string.riv_le_classique
    Rivalry.DERBY_DELLA_MADONNINA -> R.string.riv_derby_della_madonnina
    Rivalry.DERBY_D_ITALIA -> R.string.riv_derby_d_italia
    Rivalry.DERBY_DELLA_CAPITALE -> R.string.riv_derby_della_capitale
    Rivalry.RIYADH_DERBY -> R.string.riv_riyadh_derby
    Rivalry.JEDDAH_DERBY -> R.string.riv_jeddah_derby
    Rivalry.O_CLASSICO -> R.string.riv_o_classico
    Rivalry.LISBON_DERBY -> R.string.riv_lisbon_derby
    Rivalry.DE_KLASSIEKER -> R.string.riv_de_klassieker
    Rivalry.OLD_FIRM -> R.string.riv_old_firm
    Rivalry.INTERCONTINENTAL_DERBY -> R.string.riv_intercontinental_derby
    Rivalry.SUPERCLASICO -> R.string.riv_superclasico
}
