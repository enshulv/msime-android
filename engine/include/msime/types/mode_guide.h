#pragma once

namespace msime {

enum class Guide : char {
    None = '\0',
    V = 'V',
    QuickPhrase = 'K',
    DateTime = 'T',
    Radical = 'U',
    Emoji = 'E',
    Kaomoji = 'M',
    Symbol = 'S',
    SuperJianpin = 'J',
    TemporaryEnglish = 'Y',
    Japanese = 'R',
    Command = '/',
};

constexpr char letter_of(Guide guide) {
    return static_cast<char>(guide);
}

} // namespace msime
