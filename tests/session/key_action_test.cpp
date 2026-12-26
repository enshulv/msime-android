#include "support.h"

#include "msime/output.h"
#include "msime/session.h"
#include "schemes/scheme.h"

namespace {

class Stub : public msime::Scheme {
  public:
    msime::KeyAction letter(const msime::CompositionView &composition, const msime::SessionOptions &,
                            char ch) const override {
        if (ch == 'x') return msime::KeyAction::Reject;
        if (composition.keys.size() == 1 && ch == 'i') return msime::KeyAction::AcceptAndCommit;
        if (composition.keys.size() == 2) return msime::KeyAction::CommitAndRestart;
        return msime::KeyAction::Accept;
    }

    msime::Reading read(const msime::Query &query, const std::string &) const override {
        msime::Reading reading;
        reading.kind = msime::Reading::Kind::Pinyin;
        reading.input = query.composition.keys;
        return reading;
    }
};

class FourCodes : public msime::Scheme {
  public:
    msime::KeyAction letter(const msime::CompositionView &composition, const msime::SessionOptions &,
                            char) const override {
        return composition.keys.size() == 3 ? msime::KeyAction::AcceptAndCommitIfSole : msime::KeyAction::Accept;
    }

    msime::Reading read(const msime::Query &query, const std::string &) const override {
        msime::Reading reading;
        reading.kind = msime::Reading::Kind::Code;
        reading.input = query.composition.keys;
        return reading;
    }
};

class FifthCode : public FourCodes {
  public:
    msime::KeyAction letter(const msime::CompositionView &composition, const msime::SessionOptions &,
                            char) const override {
        return composition.keys.size() == 4 ? msime::KeyAction::CommitAndRestart : msime::KeyAction::Accept;
    }
};

msime::KeyResult type(msime::Session &session, const std::string &keys) {
    session.clear_composition();
    msime::KeyResult result;
    for (char key : keys) result = session.input_letter(key);
    return result;
}

} // namespace

int main(int argc, char **argv) {
    const std::string dict = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    msime::Dictionary pinyin;
    CHECK(pinyin.load(dict + "/pinyin.msd"));
    msime::UserDictionary user;
    msime::Session session;
    session.set_dictionary(&pinyin);
    session.set_user_dictionary(&user);
    session.use_scheme(msime::InputScheme::Quanpin, std::make_unique<Stub>());

    msime::KeyResult result = session.input_letter('x');
    CHECK(!result.accepted);
    CHECK(session.raw().empty());

    result = session.input_letter('n');
    CHECK(result.accepted && result.committed.empty());
    result = session.input_letter('i');
    CHECK(result.accepted);
    CHECK(result.committed == "你");
    CHECK(session.raw().empty());
    CHECK(session.candidates().empty());

    session.input_letter('h');
    session.input_letter('a');
    CHECK(session.raw() == "ha");
    const std::string first = session.candidates().front().text;
    result = session.input_letter('n');
    CHECK(result.accepted);
    CHECK(result.committed == first);
    CHECK(session.raw() == "n");
    CHECK(!session.candidates().empty());

    msime::Dictionary wubi;
    CHECK(wubi.load(dict + "/wubi86.msd"));
    session.set_wubi_dictionary(&wubi);
    session.use_scheme(msime::InputScheme::Quanpin, std::make_unique<FourCodes>());

    result = type(session, "wftc");
    CHECK(result.accepted);
    CHECK(result.committed == "什么");
    CHECK(session.raw().empty());
    CHECK(user.find(msime::DictionaryKind::Wubi86, "wftc", "什么") == nullptr);

    std::string shared;
    for (const auto &item : wubi.lookup_raw_prefix("g", 4000)) {
        if (item->key.size() == 4 && item->key.find('z') == std::string::npos && wubi.lookup(item->key).size() > 1) {
            shared = item->key;
            break;
        }
    }
    CHECK(!shared.empty());
    result = type(session, shared);
    CHECK(result.accepted && result.committed.empty());
    CHECK(session.raw() == shared);
    CHECK(session.candidates().size() > 1);

    result = type(session, "zzzz");
    CHECK(result.accepted && result.committed.empty());
    CHECK(session.raw() == "zzzz");

    session.use_scheme(msime::InputScheme::Quanpin, std::make_unique<FifthCode>());
    result = type(session, "zzzzw");
    CHECK(result.accepted && result.committed.empty());
    CHECK(session.raw() == "zzzzw");
    result = type(session, "wftcw");
    CHECK(result.committed == "什么");
    CHECK(session.raw() == "w");

    session.state<msime::ShownText>().converter = msime::Converter::load(dict + "/../opencc");
    CHECK(session.set_option("input.character_set", 1));
    session.use_scheme(msime::InputScheme::Quanpin, std::make_unique<FourCodes>());
    result = type(session, "wftc");
    CHECK(result.committed == "什麼");

    return report();
}
