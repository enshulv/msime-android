#pragma once

#include "msime/capi.h"
#include "msime/learning/user_data.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/resources/shuangpin_layouts.h"
#include "msime/session.h"
#include "schemes/scheme.h"

#include <memory>
#include <string>

struct MsimeSession {
    msime::Dictionary pinyin;
    msime::Dictionary english;
    msime::Dictionary wubi;
    msime::Dictionary zhuyin;
    msime::HelpcodeTable helpcode;
    msime::HelpcodeTable shuangpin_helpcode;
    msime::ShuangpinLayouts layouts;
    std::shared_ptr<msime::learning::UserData> data;
    msime::Session session;
    std::string buffer;
    std::string spelled;
    std::string key_commit;
    std::string dictionary_directory;
    msime::CompositionReading reading;

    void attach(std::shared_ptr<msime::learning::UserData> opened) {
        session.set_user_dictionary(&opened->words());
        session.set_quick_phrases(&opened->phrases());
        data = std::move(opened);
    }

    MsimeSession() {
        session.set_dictionary(&pinyin);
        session.set_english_dictionary(&english);
        session.set_wubi_dictionary(&wubi);
        session.set_zhuyin_dictionary(&zhuyin);
        session.set_helpcode_tables({&helpcode, &shuangpin_helpcode});
        msime::NamedScheme shuangpin = msime::make_installed_shuangpin({&layouts, &shuangpin_helpcode, &pinyin});
        session.use_scheme(shuangpin.name, std::move(shuangpin.scheme));
        attach(msime::learning::UserData::open("", {}));
    }
};
