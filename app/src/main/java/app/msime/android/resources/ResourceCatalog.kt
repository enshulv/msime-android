/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import app.msime.android.R
import app.msime.android.engine.HandwritingModel
import java.io.File

const val JAPANESE_DICTIONARY = "japanese-dictionary"
const val JAPANESE_DICTIONARY_FILE = "japanese.dat"
const val LANGUAGE_MODEL = "language-model"
const val LANGUAGE_MODEL_FILE = "sc.lm"
const val ENGLISH_PHRASES = "english-phrases"
const val ENGLISH_PHRASES_FILE = "english_phrases.msd"
const val PACK_DISCIPLINES = "pack-disciplines"
const val PACK_WORKS = "pack-works"
const val PACK_PLACES_BRANDS = "pack-places-brands"
const val PACK_NAMES = "pack-names"
const val HANDWRITING_SIMPLIFIED = "handwriting-zh_CN"
const val HANDWRITING_ENGLISH = "handwriting-latin"
const val HANDWRITING_MODEL_FILE = "model"

const val STREAMING_SPEECH_MODEL = "x-asr-zh-en-streaming"
const val SENTENCE_SPEECH_MODEL = "x-asr-zh-en-offline"
const val SENSE_VOICE_MODEL = "sense-voice-small"
const val SPEECH_DETECTOR = "silero-vad"
const val SPEECH_DETECTOR_FILE = "silero_vad.onnx"

private val streamingSpeechDigests = mapOf(
    "encoder.int8.onnx" to "908596dcc137a73b95be908ca55e88caa1b3dbbe8027c171615f4b0609c5eb1e",
    "decoder.onnx" to "a1cbc9eac2d5e3fb6617a218c67ad6daaa7f4e0fd225f08b2c22ab0413c8c257",
    "joiner.int8.onnx" to "aedb7fa697b2ab43f20499826fff7c997eea7d67db77be97769aeeeb726e63b3",
    "tokens.txt" to "b818a60878b9aae978cbb8ad594acbd403d76d1af2e31ef4197c84e2dbdba27c"
)
private val sentenceSpeechDigests = mapOf(
    "encoder-epoch-99-avg-1.int8.onnx" to "7f6aa62056efd8af9da13e0faa81cd3f284d2fb2e3b63de56fd2dfd3450910dc",
    "decoder-epoch-99-avg-1.onnx" to "72f47405d3c1033bebccbef82f90071e7b4ba3e71b9c986f2b74244b25723aed",
    "joiner-epoch-99-avg-1.int8.onnx" to "aedb7fa697b2ab43f20499826fff7c997eea7d67db77be97769aeeeb726e63b3",
    "tokens.txt" to "b818a60878b9aae978cbb8ad594acbd403d76d1af2e31ef4197c84e2dbdba27c"
)
private val senseVoiceDigests = mapOf(
    "model.int8.onnx" to "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51",
    "tokens.txt" to "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc"
)

val STREAMING_SPEECH_MODEL_FILES = streamingSpeechDigests.keys.toList()
val SENTENCE_SPEECH_MODEL_FILES = sentenceSpeechDigests.keys.toList()
val SENSE_VOICE_MODEL_FILES = senseVoiceDigests.keys.toList()

val ResourceSpec.verifiedBeforeLoad: Boolean
    get() = id == LANGUAGE_MODEL

private const val LANGUAGE_MODEL_RELEASE =
    "https://github.com/metasequoiaime/chinese-ime-lm/releases/download/language-model-libime-20260629"
private const val DATA_RELEASE = "https://github.com/metasequoiaime/msime-android/releases/download/resources-v1"
private const val SPEECH_MODELS = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models"
private const val LARGEST_SPEECH_FILE = 512L shl 20
private const val X_ASR_UNPACKED_LIMIT = 256L shl 20
private const val SENSE_VOICE_UNPACKED_LIMIT = 320L shl 20

private fun xAsr(
    id: String,
    name: Int,
    purpose: Int,
    version: String,
    archive: String,
    sha256: String,
    bytes: Long,
    digests: Map<String, String>
) = ResourceSpec(
    id = id,
    name = name,
    purpose = purpose,
    version = version,
    url = "$SPEECH_MODELS/$archive",
    bytes = bytes,
    sha256 = sha256,
    licence = R.string.licence_apache,
    attribution = R.string.resource_xasr_credit,
    unpack = Unpack.TarBz2(digests.keys.toList(), X_ASR_UNPACKED_LIMIT, digests),
    sizeLimit = LARGEST_SPEECH_FILE
)

private val speechResources = listOf(
    xAsr(
        STREAMING_SPEECH_MODEL,
        R.string.resource_speech_streaming,
        R.string.resource_speech_streaming_purpose,
        "2026-06-05",
        "sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05.tar.bz2",
        "fa5f63d618e5a01526e275a358bb7772e403f84808a4769fba52cffd8160bf74",
        133_895_136,
        streamingSpeechDigests
    ),
    xAsr(
        SENTENCE_SPEECH_MODEL,
        R.string.resource_speech_sentence,
        R.string.resource_speech_sentence_purpose,
        "2026-06-03",
        "sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03.tar.bz2",
        "5d02c36d7b44e886b7c8f0d8e051f8713acab96c264bb6ef9e718be39a6a2224",
        136_396_739,
        sentenceSpeechDigests
    ),
    ResourceSpec(
        id = SENSE_VOICE_MODEL,
        name = R.string.resource_speech_sense_voice,
        purpose = R.string.resource_speech_sense_voice_purpose,
        version = "2024-07-17",
        url = "$SPEECH_MODELS/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17.tar.bz2",
        bytes = 163_002_883,
        sha256 = "7d1efa2138a65b0b488df37f8b89e3d91a60676e416f515b952358d83dfd347e",
        licence = R.string.licence_funasr,
        attribution = R.string.credit_sense_voice,
        unpack = Unpack.TarBz2(SENSE_VOICE_MODEL_FILES, SENSE_VOICE_UNPACKED_LIMIT, senseVoiceDigests),
        sizeLimit = LARGEST_SPEECH_FILE
    ),
    ResourceSpec(
        id = SPEECH_DETECTOR,
        name = R.string.resource_speech_detector,
        purpose = R.string.resource_speech_detector_purpose,
        version = "silero",
        url = "$SPEECH_MODELS/$SPEECH_DETECTOR_FILE",
        bytes = 643_854,
        sha256 = "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6",
        licence = R.string.licence_mit,
        attribution = R.string.credit_silero,
        unpack = Unpack.Single(SPEECH_DETECTOR_FILE)
    )
)

private const val TEGAKI = "https://github.com/tegaki/tegaki/releases/download/v0.3"

private fun readableByZinnia(file: File) = HandwritingModel.open(file)?.use { true } ?: false

private fun handwriting(id: String, name: Int, archive: String, sha256: String, bytes: Long) = ResourceSpec(
    id = id,
    name = name,
    purpose = R.string.resource_handwriting_purpose,
    version = "0.3",
    url = "$TEGAKI/$archive",
    bytes = bytes,
    sha256 = sha256,
    licence = R.string.licence_lgpl,
    attribution = R.string.credit_tegaki,
    unpack = Unpack.Zip(
        listOf(ZipMember(".model", HANDWRITING_MODEL_FILE, true), ZipMember("COPYING", "COPYING", false))
    ),
    importRule = ImportRule.PASSES_CHECK,
    check = ::readableByZinnia
)

private const val PACK_VERSION = "seed-c8fbcc84"
private fun pack(id: String, name: Int, bytes: Long, sha256: String, licence: Int, attribution: Int) = ResourceSpec(
    id = id,
    name = name,
    purpose = R.string.resource_pack_purpose,
    version = PACK_VERSION,
    url = null,
    bytes = bytes,
    sha256 = sha256,
    licence = licence,
    attribution = attribution,
    unpack = Unpack.Single("$id.msd"),
    offered = false
)

val resourceCatalog: List<ResourceSpec> = listOf(
    ResourceSpec(
        id = JAPANESE_DICTIONARY,
        name = R.string.resource_japanese,
        purpose = R.string.resource_japanese_purpose,
        version = "mozc-9fbd649",
        url = "$DATA_RELEASE/$JAPANESE_DICTIONARY_FILE",
        bytes = 65_439_608,
        sha256 = "3e9da3c31267b4f1071fd0b669e5e84db50635091f31bc54c9ca1883ef7cff02",
        licence = R.string.resource_japanese_licence,
        attribution = R.string.credit_mozc,
        unpack = Unpack.Single(JAPANESE_DICTIONARY_FILE)
    ),
    ResourceSpec(
        id = LANGUAGE_MODEL,
        name = R.string.resource_language_model,
        purpose = R.string.resource_language_model_purpose,
        version = "20260629",
        url = "$LANGUAGE_MODEL_RELEASE/$LANGUAGE_MODEL_FILE",
        bytes = 34_736_327,
        sha256 = "3588b3942c8fd62e1a6bd3bae8c7cadc0faf928c175b245224ed475862218387",
        licence = R.string.licence_lgpl_later,
        attribution = R.string.resource_language_model_attribution,
        unpack = Unpack.Single(LANGUAGE_MODEL_FILE)
    ),
    ResourceSpec(
        id = ENGLISH_PHRASES,
        name = R.string.resource_english_phrases,
        purpose = R.string.resource_english_phrases_purpose,
        version = "ecdict-c677f22e",
        url = "$DATA_RELEASE/$ENGLISH_PHRASES_FILE",
        bytes = 21_996_864,
        sha256 = "02c357533629518b1be3fb5c11e4d4e887de6935540ed0744da4c7f89de549ce",
        licence = R.string.licence_mit,
        attribution = R.string.resource_english_phrases_attribution,
        unpack = Unpack.Single(ENGLISH_PHRASES_FILE)
    ),
    pack(
        PACK_DISCIPLINES,
        R.string.resource_pack_disciplines,
        2_489_729,
        "c679204122d6f965a0c4b36f0ed402546c3041d7fb1ca647d77812ef4bf1feb4",
        R.string.licence_cc_by_sa,
        R.string.resource_pack_disciplines_attribution
    ),
    pack(
        PACK_WORKS,
        R.string.resource_pack_works,
        455_470,
        "fcae1cb24c6d1c8e45b59ff09396c98f4059fe03641180836fcbb900d8d44d75",
        R.string.licence_cc_by_sa,
        R.string.resource_wikipedia_attribution
    ),
    pack(
        PACK_PLACES_BRANDS,
        R.string.resource_pack_places,
        95_742,
        "a15a745567ca7b485d52b55a76cd0128c2b90b4e8a87aaa0d1e625540738db76",
        R.string.resource_pack_places_licence,
        R.string.resource_pack_places_attribution
    ),
    pack(
        PACK_NAMES,
        R.string.resource_pack_names,
        1_058_738,
        "d9e292069bec424ea074583bc17ea525323f7a776c006c76929c831283ef86dd",
        R.string.resource_pack_names_licence,
        R.string.resource_pack_names_attribution
    ),
    handwriting(
        HANDWRITING_SIMPLIFIED,
        R.string.resource_handwriting_chinese,
        "tegaki-zinnia-simplified-chinese-0.3.zip",
        "45bb61a9a5e1ff571de9ac0711c316f29a064260feea6f5db6979ecd980498a3",
        18_680_168
    ),
    ResourceSpec(
        id = HANDWRITING_ENGLISH,
        name = R.string.resource_handwriting_latin,
        purpose = R.string.resource_handwriting_latin_purpose,
        version = "1",
        url = "$DATA_RELEASE/$HANDWRITING_MODEL_FILE",
        bytes = 481_496,
        sha256 = "23f27ca9cf1eb767ec51315a81af8632c9859d7ff5ea28a7fc681c77b9532025",
        licence = R.string.resource_hershey_licence,
        attribution = R.string.resource_handwriting_latin_attribution,
        unpack = Unpack.Single(HANDWRITING_MODEL_FILE),
        importRule = ImportRule.PASSES_CHECK,
        check = ::readableByZinnia
    )
) + speechResources
