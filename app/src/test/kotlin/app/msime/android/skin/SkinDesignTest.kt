package app.msime.android.skin

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private val JPEG = byteArrayOf(-1, -40, -1, 1, 2)
private val PNG = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 1)
private val GIF87 = "GIF87a.".toByteArray()
private val GIF89 = "GIF89a.".toByteArray()
private val WEBP = "RIFF0000WEBP".toByteArray()

private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

private fun jpegOf(size: Int): ByteArray = ByteArray(size).also { JPEG.copyInto(it) }

internal val FULL_DESIGN = SkinDesign(
    background = 0x000000,
    keyBackground = 0xFFFFFF,
    keyForeground = 0x010203,
    accent = 0x040506,
    actionBackground = 0x070809,
    cornerRadius = 12.5,
    borderWidth = 1.5,
    shadow = 0.15,
    pattern = SkinPattern.WAVES,
    monospaced = true,
    keyShape = KeyShape.TICKET,
    keyMaterial = KeyMaterial.GLASS,
    keyOpacity = 0.6,
    gradientEnd = 0x123456,
    gradientHorizontal = true,
    patternOpacity = 0.3,
    customBorderColor = 0x654321,
    photo = SkinPhoto(JPEG),
    photoShade = 0.5,
    photoPosition = 0.75,
    soundPack = "wood-2",
    pressAnimation = PressAnimation.RIPPLE
)

@RunWith(RobolectricTestRunner::class)
class SkinDesignTest {
    private fun stored(body: String) = SkinDesign.fromStored(JSONObject(body))

    private fun community(body: String) = SkinDesign.fromCommunity(JSONObject(body))

    @Test
    fun anEmptyObjectIsTheDefaultDesignInBothReadings() {
        assertEquals(SkinDesign(), stored("{}"))
        assertEquals(SkinDesign(), community("{}"))
    }

    @Test
    fun everyFieldSurvivesAWriteAndARead() {
        val text = FULL_DESIGN.toJson(photo = true).toString()

        assertEquals(FULL_DESIGN, stored(text))
    }

    @Test
    fun theWrittenKeysAreThoseTheReleasedAppReads() {
        val keys = SkinDesign().toJson(photo = true).keys().asSequence().toSet()

        assertEquals(
            setOf(
                "background", "keyBackground", "keyForeground", "accent", "actionBackground", "cornerRadius",
                "borderWidth", "shadow", "pattern", "monospaced", "keyShape", "keyMaterial", "keyOpacity",
                "gradientHorizontal", "patternOpacity", "photoShade", "photoPosition", "soundPack", "pressAnimation"
            ),
            keys
        )
        val full = FULL_DESIGN.toJson(photo = true)
        assertEquals(
            keys + "gradientEnd" + "customBorderColor" + "photo",
            full.keys().asSequence().toSet()
        )
        assertEquals("ticket", full.getString("keyShape"))
        assertEquals("glass", full.getString("keyMaterial"))
        assertEquals("ripple", full.getString("pressAnimation"))
        assertEquals(3, full.get("pattern"))
    }

    @Test
    fun aWriteWithoutPhotoLeavesOnlyThePhotoOut() {
        val written = stored(FULL_DESIGN.toJson(photo = false).toString())

        assertEquals(FULL_DESIGN.copy(photo = null), written)
    }

    @Test
    fun aColourOutsideTheRangeOrNotAnIntegerIsTheDefault() {
        for (value in listOf("-1", "16777216", "15.0", "1.5", "\"7\"", "true", "null", "4294967296")) {
            val design = stored(
                """{"background":$value,"keyBackground":$value,"keyForeground":$value,""" +
                    """"accent":$value,"actionBackground":$value}"""
            )

            assertEquals(value, SkinDesign(), design)
        }
        assertEquals(0xFFFFFF, stored("""{"accent":16777215}""").accent)
        assertEquals(0, stored("""{"accent":0}""").accent)
    }

    @Test
    fun aNumberIsClampedAndSomethingElseIsTheDefault() {
        val low = stored(
            """{"cornerRadius":-3,"borderWidth":-1,"shadow":-1,"keyOpacity":0,"patternOpacity":-1,""" +
                """"photoShade":-1,"photoPosition":-1}"""
        )
        val high = stored(
            """{"cornerRadius":99,"borderWidth":9,"shadow":1,"keyOpacity":2,"patternOpacity":1,""" +
                """"photoShade":1,"photoPosition":2}"""
        )

        assertEquals(
            listOf(0.0, 0.0, 0.0, 0.25, 0.0, 0.0, 0.0),
            with(low) {
                listOf(cornerRadius, borderWidth, shadow, keyOpacity, patternOpacity, photoShade, photoPosition)
            }
        )
        assertEquals(
            listOf(20.0, 2.0, 0.4, 1.0, 0.5, 0.8, 1.0),
            with(high) {
                listOf(cornerRadius, borderWidth, shadow, keyOpacity, patternOpacity, photoShade, photoPosition)
            }
        )
        assertEquals(
            SkinDesign(),
            stored(
                """{"cornerRadius":"3","borderWidth":true,"shadow":null,"keyOpacity":"x","patternOpacity":[],""" +
                    """"photoShade":{},"photoPosition":"1"}"""
            )
        )
    }

    @Test
    fun thePatternIsClampedWhenAnIntegerAndNoneOtherwise() {
        assertEquals(SkinPattern.WAVES, stored("""{"pattern":7}""").pattern)
        assertEquals(SkinPattern.NONE, stored("""{"pattern":-7}""").pattern)
        assertEquals(SkinPattern.GRID, stored("""{"pattern":2}""").pattern)
        assertEquals(SkinPattern.NONE, stored("""{"pattern":2.0}""").pattern)
        assertEquals(SkinPattern.NONE, stored("""{"pattern":"2"}""").pattern)
    }

    @Test
    fun unknownNamesAndWrongFlagsFallBack() {
        val design = stored(
            """{"monospaced":"true","gradientHorizontal":1,"keyShape":"star","keyMaterial":"Glass",""" +
                """"pressAnimation":"spin","soundPack":"A b","unknown":1,"iosLayout":{}}"""
        )

        assertEquals(SkinDesign(), design)
    }

    @Test
    fun everyListedNameIsRead() {
        for (shape in KeyShape.values()) {
            assertEquals(shape, stored("""{"keyShape":"${shape.name.lowercase()}"}""").keyShape)
        }
        for (material in KeyMaterial.values()) {
            assertEquals(material, stored("""{"keyMaterial":"${material.name.lowercase()}"}""").keyMaterial)
        }
        for (animation in PressAnimation.values()) {
            assertEquals(animation, stored("""{"pressAnimation":"${animation.name.lowercase()}"}""").pressAnimation)
        }
    }

    @Test
    fun theSoundPackKeepsOnlyWellFormedNames() {
        val longest = "a".repeat(64)

        assertEquals(longest, stored("""{"soundPack":"$longest"}""").soundPack)
        assertEquals("silent", stored("""{"soundPack":"silent"}""").soundPack)
        for (bad in listOf("a".repeat(65), "-a", "", "A", "a_b", "../a")) {
            assertEquals(bad, "default", stored("""{"soundPack":"$bad"}""").soundPack)
        }
    }

    @Test
    fun aMissingGradientIsNoneAndABrokenOneIsTheBackground() {
        assertNull(stored("""{"background":5}""").gradientEnd)
        assertNull(stored("""{"gradientEnd":null}""").gradientEnd)
        assertEquals(5, stored("""{"background":5,"gradientEnd":-1}""").gradientEnd)
        assertEquals(5, stored("""{"background":5,"gradientEnd":"red"}""").gradientEnd)
        assertEquals(6, stored("""{"gradientEnd":6}""").gradientEnd)
    }

    @Test
    fun aBrokenBorderColourMeansTheAccentIsUsed() {
        assertNull(stored("""{"customBorderColor":-1}""").customBorderColor)
        assertNull(stored("""{"customBorderColor":null}""").customBorderColor)
        assertEquals(9, stored("""{"customBorderColor":9}""").customBorderColor)
    }

    @Test
    fun theFiveFileHeadsAreAcceptedAsPhotos() {
        for (bytes in listOf(JPEG, PNG, GIF87, GIF89, WEBP)) {
            assertEquals(SkinPhoto(bytes), stored("""{"photo":"${base64(bytes)}"}""").photo)
            assertEquals(SkinPhoto(bytes), community("""{"photo":"${base64(bytes)}"}""")?.photo)
        }
    }

    @Test
    fun anUnreadablePhotoIsDroppedLocallyAndRefusedFromTheCommunity() {
        val good = base64(JPEG)
        val bad = listOf(
            base64("plain text".toByteArray()),
            base64("RIFF0000WAVE".toByteArray()),
            good.trimEnd('='),
            good.substring(0, 4) + "\\n" + good.substring(4),
            "$good ",
            "!!!!",
            base64(jpegOf(512001))
        )
        for (photo in bad) {
            val design = stored("""{"accent":3,"photo":"$photo"}""")

            assertEquals(photo.take(20), SkinDesign(accent = 3), design)
            assertNull(photo.take(20), community("""{"photo":"$photo"}"""))
        }
        assertNull(stored("""{"photo":7}""").photo)
        assertNull(community("""{"photo":7}"""))
    }

    @Test
    fun aPhotoAtTheSizeLimitIsKept() {
        val largest = jpegOf(512000)

        assertEquals(SkinPhoto(largest), stored("""{"photo":"${base64(largest)}"}""").photo)
        assertEquals(SkinPhoto(largest), community("""{"photo":"${base64(largest)}"}""")?.photo)
    }

    @Test
    fun theCommunityReadingRefusesWhatTheLocalOneRepairs() {
        val refused = listOf(
            "background" to "16777216", "keyBackground" to "-1", "keyForeground" to "1.5", "accent" to "\"1\"",
            "actionBackground" to "true", "cornerRadius" to "20.5", "borderWidth" to "2.1", "shadow" to "0.41",
            "keyOpacity" to "0.2", "patternOpacity" to "0.6", "photoShade" to "0.9", "photoPosition" to "1.1",
            "cornerRadius" to "-0.5", "pattern" to "4", "pattern" to "-1", "pattern" to "1.5",
            "monospaced" to "1", "gradientHorizontal" to "\"no\"", "keyShape" to "\"star\"",
            "keyMaterial" to "\"wool\"", "keyShape" to "3", "gradientEnd" to "-1", "customBorderColor" to "16777216",
            "cornerRadius" to "\"8\""
        )
        for ((key, value) in refused) {
            assertNull("$key=$value", community("""{"$key":$value}"""))
        }
    }

    @Test
    fun theCommunityReadingTakesNullAsMissingAndDropsWhatTheServiceNeverSends() {
        val body = """{"keyShape":null,"keyMaterial":null,"keyOpacity":null,"gradientEnd":null,""" +
            """"customBorderColor":null,"photo":null,"background":null,"pattern":null,""" +
            """"soundPack":"wood","pressAnimation":"lift","extra":{}}"""

        assertEquals(SkinDesign(), community(body))
    }

    @Test
    fun theCommunityReadingAcceptsEveryLimit() {
        val design = community(
            """{"cornerRadius":20,"borderWidth":2,"shadow":0.4,"keyOpacity":0.25,"patternOpacity":0.5,""" +
                """"photoShade":0.8,"photoPosition":1,"pattern":3,"background":16777215,"monospaced":true}"""
        )

        assertNotNull(design)
        assertEquals(
            SkinDesign(
                cornerRadius = 20.0,
                borderWidth = 2.0,
                shadow = 0.4,
                keyOpacity = 0.25,
                patternOpacity = 0.5,
                photoShade = 0.8,
                photoPosition = 1.0,
                pattern = SkinPattern.WAVES,
                background = 0xFFFFFF,
                monospaced = true
            ),
            design
        )
    }
}
