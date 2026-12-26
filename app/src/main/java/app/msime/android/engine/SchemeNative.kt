package app.msime.android.engine

private object SchemeNative {
    init {
        System.loadLibrary("msime")
    }

    @JvmStatic external fun typesPinyinLetters(scheme: Int): Boolean

    @JvmStatic external fun shuangpinCodes(scheme: Int): Boolean

    @JvmStatic external fun fullPinyin(scheme: Int): Boolean

    @JvmStatic external fun spellsZhuyin(scheme: Int): Boolean

    @JvmStatic external fun spellsPinyin(scheme: Int): Boolean

    @JvmStatic external fun loadsCodeTable(scheme: Int): Boolean
}

val EngineScheme.typesPinyinLetters: Boolean get() = SchemeNative.typesPinyinLetters(id)

val EngineScheme.shuangpinCodes: Boolean get() = SchemeNative.shuangpinCodes(id)

val EngineScheme.fullPinyin: Boolean get() = SchemeNative.fullPinyin(id)

val EngineScheme.spellsZhuyin: Boolean get() = SchemeNative.spellsZhuyin(id)

val EngineScheme.spellsPinyin: Boolean get() = SchemeNative.spellsPinyin(id)

val EngineScheme.loadsCodeTable: Boolean get() = SchemeNative.loadsCodeTable(id)
