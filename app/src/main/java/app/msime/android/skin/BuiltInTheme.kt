/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Keyboard theme presets are adapted from fcitx5-android
 * data/theme/ThemePreset.kt.
 */
package app.msime.android.skin

sealed interface ThemeColors {
    class Full(
        val background: Long,
        val bar: Long,
        val keyboard: Long,
        val keyBackground: Long,
        val keyText: Long,
        val candidateText: Long,
        val candidateComment: Long,
        val altKeyBackground: Long,
        val altKeyText: Long,
        val accentKeyBackground: Long,
        val accentKeyText: Long,
        val keyPressHighlight: Long,
        val keyShadow: Long,
        val popupBackground: Long,
        val popupText: Long,
        val spaceBar: Long,
        val divider: Long,
        val clipboardEntry: Long,
        val activeBackground: Long,
        val activeForeground: Long
    ) : ThemeColors

    class Released(
        val panel: Long,
        val key: Long,
        val function: Long,
        val text: Long,
        val secondary: Long,
        val accent: Long
    ) : ThemeColors
}

enum class BuiltInTheme(val id: String, val dark: Boolean, val colors: ThemeColors) {
    MATERIAL_LIGHT(
        "material_light",
        dark = false,
        ThemeColors.Full(
            0xffeceff1, 0xffe4e7e9, 0xffeceff1, 0xfffbfbfc, 0xff37474f,
            0xff37474f, 0xff7a858a, 0xffdfe2e4, 0xff7a858a,
            0xff5cb5ab, 0xffffffff, 0x1f000000, 0xffc0c3c4,
            0xffd9dbdd, 0xff37474f, 0xffc9ced1, 0x1f000000,
            0xfffbfbfc, 0xff80cbc4, 0xff37474f
        )
    ),

    MATERIAL_DARK(
        "material_dark",
        dark = true,
        ThemeColors.Full(
            0xff263238, 0xff21272b, 0xff263238, 0xff404a50, 0xffd9dbdc,
            0xffd9dbdc, 0xffadb1b3, 0xff313c42, 0xffadb1b3,
            0xff6eaca8, 0xffffffff, 0x33ffffff, 0xff1f292e,
            0xff3c474c, 0xffffffff, 0xff3b464c, 0x1fffffff,
            0xff404a50, 0xff4db6ac, 0xffffffff
        )
    ),

    PIXEL_LIGHT(
        "pixel_light",
        dark = false,
        ThemeColors.Full(
            0xffeeeeee, 0xffeeeeee, 0xfffafafa, 0xffffffff, 0xff212121,
            0xff212121, 0xff6e6e6e, 0xffe1e1e1, 0xff6e6e6e,
            0xff4285f4, 0xffffffff, 0x1f000000, 0xffc2c2c2,
            0xffeeeeee, 0xff212121, 0xffdbdbdb, 0x1f000000,
            0xffffffff, 0xff5e97f6, 0xffffffff
        )
    ),

    PIXEL_DARK(
        "pixel_dark",
        dark = true,
        ThemeColors.Full(
            0xff2d2d2d, 0xff373737, 0xff2d2d2d, 0xff464646, 0xfffafafa,
            0xfffafafa, 0xffacacac, 0xff373737, 0xffacacac,
            0xff5e97f6, 0xffffffff, 0x33ffffff, 0xff252525,
            0xff373737, 0xfffafafa, 0xff4a4a4a, 0x1fffffff,
            0xff464646, 0xff5e97f6, 0xfffafafa
        )
    ),

    NORD_DARK(
        "nord_dark",
        dark = true,
        ThemeColors.Full(
            0xff2E3440, 0xff434C5E, 0xff2E3440, 0xff4C566A, 0xffECEFF4,
            0xffECEFF4, 0xffD8DEE9, 0xff3B4252, 0xffD8DEE9,
            0xff88C0D0, 0xff2E3440, 0x33ffffff, 0xff434C5E,
            0xff434C5E, 0xffECEFF4, 0xff4C566A, 0x1fffffff,
            0xff4C566A, 0xff88C0D0, 0xff2E3440
        )
    ),

    AMOLED_BLACK(
        "amoled_black",
        dark = true,
        ThemeColors.Full(
            0xff000000, 0xff373737, 0xff000000, 0xff2e2e2e, 0xffffffff,
            0xffffffff, 0xffa1a1a1, 0xff141414, 0xffa1a1a1,
            0xff80cbc4, 0xffffffff, 0x33ffffff, 0xff000000,
            0xff373737, 0xffffffff, 0xff727272, 0x1fffffff,
            0xff2e2e2e, 0xff26a69a, 0xffffffff
        )
    ),

    TRANSPARENT_DARK(
        "transparent_dark",
        dark = true,
        ThemeColors.Full(
            0xff2d2d2d, 0x4c000000, 0x00000000, 0x4bffffff, 0xffffffff,
            0xffffffff, 0xc9ffffff, 0x0cffffff, 0xc9ffffff,
            0xff5e97f6, 0xffffffff, 0x1f000000, 0x00000000,
            0xff373737, 0xfffafafa, 0x4bffffff, 0x1fffffff,
            0x32ffffff, 0xff5e97f6, 0xfffafafa
        )
    ),

    XUANZHI_LIGHT(
        "xuanzhi_light",
        dark = false,
        ThemeColors.Full(
            0xfff3eee2, 0xffece5d6, 0xfff3eee2, 0xfffcf9f1, 0xff2b2b2b,
            0xff2b2b2b, 0xff645d50, 0xffe3dac6, 0xff463f33,
            0xff9e2b25, 0xfffff8ee, 0x1f000000, 0xffcabfa6,
            0xfffcf9f1, 0xff2b2b2b, 0xfffcf9f1, 0xffd8cfbb,
            0xfffcf9f1, 0xff9e2b25, 0xfffff8ee
        )
    ),

    YANGLIU_LIGHT(
        "yangliu_light",
        dark = false,
        ThemeColors.Full(
            0xffe6efe2, 0xffdce8d7, 0xffe6efe2, 0xfff9fcf6, 0xff1f3324,
            0xff1f3324, 0xff476049, 0xffcfdfc8, 0xff2e4a34,
            0xff356d43, 0xffffffff, 0x1f000000, 0xffb7c9b0,
            0xfff9fcf6, 0xff1f3324, 0xfff9fcf6, 0xffc3d5bd,
            0xfff9fcf6, 0xff356d43, 0xffffffff
        )
    ),

    QIUGUI_LIGHT(
        "qiugui_light",
        dark = false,
        ThemeColors.Full(
            0xfff6eddc, 0xffefe3cb, 0xfff6eddc, 0xfffffaf0, 0xff3a2c14,
            0xff3a2c14, 0xff6e5a34, 0xffead9b4, 0xff4f3d17,
            0xff805300, 0xffffffff, 0x1f000000, 0xffd2bf96,
            0xfffffaf0, 0xff3a2c14, 0xfffffaf0, 0xffddcca6,
            0xfffffaf0, 0xff805300, 0xffffffff
        )
    ),

    DAILAN_DARK(
        "dailan_dark",
        dark = true,
        ThemeColors.Full(
            0xff1f2a3a, 0xff27344a, 0xff1f2a3a, 0xff33425c, 0xffeef1f6,
            0xffeef1f6, 0xffb4bfd2, 0xff29364c, 0xffcdd6e6,
            0xffd9b45b, 0xff1f2a3a, 0x33ffffff, 0xff141c28,
            0xff3a4a66, 0xffeef1f6, 0xff33425c, 0xff3d4c66,
            0xff33425c, 0xffd9b45b, 0xff1f2a3a
        )
    ),

    SHUISHAN(
        "shuishan",
        dark = true,
        ThemeColors.Released(0xff1E1F1C, 0xff2F302C, 0xff23241F, 0xffFFFFFF, 0xff9FB5A3, 0xff7FE08E)
    ),

    LIGHT(
        "light",
        dark = false,
        ThemeColors.Released(0xffE4E6EA, 0xffFFFFFF, 0xffC8CCD3, 0xff1A1A1A, 0xff6A6F76, 0xff005FB8)
    ),

    PAPER(
        "paper",
        dark = false,
        ThemeColors.Released(0xffE6E1D5, 0xffFBF9F4, 0xffD3CCBC, 0xff1A1E1B, 0xff6E6A5E, 0xff2C7A4B)
    ),

    NIGHT(
        "night",
        dark = true,
        ThemeColors.Released(0xff0F1B22, 0xff1D3340, 0xff15252E, 0xffE6F1F4, 0xff86A6B0, 0xff4FD1C5)
    ),

    INK(
        "ink",
        dark = true,
        ThemeColors.Released(0xff111111, 0xff2A2A2A, 0xff1C1C1C, 0xffF2F2F2, 0xff9A9A9A, 0xffFFFFFF)
    );

    val released: Boolean get() = colors is ThemeColors.Released

    companion object {
        fun of(id: String): BuiltInTheme? = entries.firstOrNull { it.id == id }
    }
}
