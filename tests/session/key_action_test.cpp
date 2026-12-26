#include "support.h"

#include "msime/output.h"
#include "msime/session.h"
#include "schemes/scheme.h"

namespace {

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

    msime::Dictionary wubi;
    CHECK(wubi.load(dict + "/wubi86.msd"));
    session.set_wubi_dictionary(&wubi);
    session.use_scheme(msime::InputScheme::Quanpin, std::make_unique<FourCodes>());

    msime::KeyResult result = type(session, "wftc");
    CHECK(result.accepted);
    CHECK(result.committed == "什么");
    CHECK(session.raw().empty());
    CHECK(user.weight_of("wftc", "什么") == 0);

    std::string shared;
    for (const auto &item : wubi.entries()) {
        if (item.key.size() == 4 && item.key.find('z') == std::string::npos && wubi.lookup(item.key).size() > 1) {
            shared = item.key;
            break;
        }
    }
    CHECK(!shared.empty());
    result = type(session, shared);
    CHECK(result.accepted && result.committed.empty());
    CHECK(session.raw() == shared);
    CHECK(session.candidates().size() > 1);

    return report();
}
