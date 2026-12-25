#include "support.h"

#include <fstream>
#include <iterator>

namespace {

struct Store {
    std::string pinyin;
    std::string english;
    std::string path;

    MsimeSession *open() const {
        MsimeSession *s = msime_create();
        CHECK(msime_init(s, pinyin.c_str(), english.c_str(), path.c_str()) == 1);
        msime_set_scheme(s, 0);
        return s;
    }

    void put(const std::string &content) const {
        std::ofstream out(path, std::ios::binary | std::ios::trunc);
        out << content;
    }

    std::string bytes() const {
        std::ifstream in(path, std::ios::binary);
        return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
    }

    std::string words() const {
        MsimeSession *s = open();
        std::string out;
        for (int i = 0; i < msime_user_word_count(s); ++i) {
            out += std::string(msime_user_word_key(s, i)) + "|" + msime_user_word_text(s, i) + "|" +
                   std::to_string(msime_user_word_weight(s, i)) + ";";
        }
        msime_destroy(s);
        return out;
    }
};

const std::string kPublished = "# msime user dictionary\nni'hao\t你好呀\t3\nshi'jie\t世界观\n\n";
const std::string kLoaded = "ni'hao|你好呀|3;shi'jie|世界观|1;";
const std::string kSaved = "ni'hao\t你好呀\t3\nshi'jie\t世界观\t1\n";

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

} // namespace

int main(int argc, char **argv) {
    const std::string dict = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    const Store store{dict + "/pinyin.dict", dict + "/english.dict", "published_user.dict"};

    store.put(kPublished);
    CHECK(store.words() == kLoaded);
    CHECK(store.bytes() == kPublished);

    MsimeSession *s = store.open();
    type_letters(s, "nihao");
    CHECK(index_of(s, "你好呀") >= 0);
    std::remove(store.path.c_str());
    msime_save_user_dictionary(s);
    msime_destroy(s);
    CHECK(!std::ifstream(store.path).good());

    store.put(kPublished);
    s = store.open();
    type_letters(s, "nihao");
    const int chosen = index_of(s, "拟好");
    CHECK(chosen >= 0);
    CHECK(std::string(msime_select(s, chosen)) == "拟好");
    msime_destroy(s);
    CHECK(store.words() == kLoaded + "ni'hao|拟好|1;");
    CHECK(store.bytes() == kSaved + "ni'hao\t拟好\t1\n");

    store.put(kPublished);
    s = store.open();
    type_letters(s, "shijie");
    CHECK(index_of(s, "师姐") > 0);
    CHECK(msime_pin_candidate(s, "师姐") == 1);
    msime_destroy(s);
    CHECK(store.words().find("shi'jie|师姐|") != std::string::npos);
    s = store.open();
    type_letters(s, "shijie");
    CHECK(std::string(msime_candidate_text(s, 0)) == "师姐");
    msime_destroy(s);

    store.put(kPublished);
    s = store.open();
    CHECK(msime_user_remove_word(s, "你好呀") == 1);
    msime_destroy(s);
    CHECK(store.words() == "shi'jie|世界观|1;");

    store.put(kPublished);
    s = store.open();
    type_letters(s, "shijie");
    CHECK(msime_delete_candidate(s, "世界观") == 1);
    msime_destroy(s);
    CHECK(store.words() == "ni'hao|你好呀|3;");

    store.put(kPublished);
    s = store.open();
    CHECK(msime_user_add_word(s, "ce'shi", "测试词") == 1);
    msime_destroy(s);
    CHECK(store.words() == kLoaded + "ce'shi|测试词|10;");

    std::remove(store.path.c_str());
    return report();
}
