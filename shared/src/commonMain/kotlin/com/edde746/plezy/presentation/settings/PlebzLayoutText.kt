package com.edde746.plezy.presentation.settings

import com.edde746.plezy.settings.LayoutMode
import com.edde746.plezy.strings.T

/** Plebz: [mode]'s name in the Layout row (Appearance). */
internal fun layoutModeLabel(mode: LayoutMode): String = when (mode) {
    LayoutMode.AUTO -> T.plebzLayout.auto
    LayoutMode.TV -> T.plebzLayout.tv
    LayoutMode.TABLET -> T.plebzLayout.tablet
    LayoutMode.PHONE -> T.plebzLayout.phone
    LayoutMode.DESKTOP -> T.plebzLayout.desktop
}

/** Plebz: what [mode] is for, under its name in the Layout row's choices; none for Automatic. */
internal fun layoutModeDescription(mode: LayoutMode): String? = when (mode) {
    LayoutMode.AUTO -> null
    LayoutMode.TV -> T.plebzLayout.tvDescription
    LayoutMode.TABLET -> T.plebzLayout.tabletDescription
    LayoutMode.PHONE -> T.plebzLayout.phoneDescription
    LayoutMode.DESKTOP -> T.plebzLayout.desktopDescription
}
