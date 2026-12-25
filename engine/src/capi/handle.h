#pragma once

#include "msime/capi.h"
#include "msime/learning/user_data.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/session.h"

#include <memory>
#include <string>

struct MsimeSession {
    msime::Dictionary pinyin;
    msime::Dictionary english;
    msime::Dictionary wubi;
    msime::Dictionary zhuyin;
    msime::HelpcodeTable helpcode;
    std::shared_ptr<msime::learning::UserData> data;
    msime::Session session;
    std::string buffer;
    std::string key_commit;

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
        session.set_helpcode_table(&helpcode);
        attach(msime::learning::UserData::open(""));
    }
};
