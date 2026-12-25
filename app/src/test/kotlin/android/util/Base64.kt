package android.util

object Base64 {
    const val NO_WRAP = 2

    @JvmStatic
    fun encodeToString(input: ByteArray, flags: Int): String {
        require(flags == NO_WRAP)
        return java.util.Base64.getEncoder().encodeToString(input)
    }

    @JvmStatic
    fun decode(str: String, flags: Int): ByteArray {
        require(flags == NO_WRAP)
        return java.util.Base64.getDecoder().decode(str)
    }
}
