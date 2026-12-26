#include "msime/capi.h"
#include "msime/capi/output.h"
#include "msime/resources/grid.h"
#include "msime/shuangpin/tables.h"

#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <string>
#include <vector>

namespace {

constexpr int kShownCandidates = 8;
constexpr int kOptionCount = 17;
constexpr int kShuangpinCount = 9;

struct Options {
    int scheme = 0;
    int grid = 0;
    int mode = 0;
    int shuangpin = 0;
    unsigned fuzzy = 0;
};

class Replay {
  public:
    Replay(std::string dict_dir, const std::string &user_path) : dict_dir_(std::move(dict_dir)) {
        std::filesystem::remove_all(user_path);
        session_ = msime_create();
        const std::string pinyin = dict_dir_ + "/pinyin.msd";
        const std::string english = dict_dir_ + "/english.msd";
        if (!msime_init(session_, pinyin.c_str(), english.c_str(), user_path.c_str())) {
            std::fprintf(stderr, "cannot load %s\n", pinyin.c_str());
            std::exit(2);
        }
        msime_use_converter(session_, msime_load_converter((dict_dir_ + "/../opencc").c_str()));
    }

    ~Replay() { msime_destroy(session_); }

    MsimeSession *session() const { return session_; }

    const std::string &dict_dir() const { return dict_dir_; }

    void load_wubi(const std::string &name) {
        require(msime_load_wubi_dict(session_, (dict_dir_ + "/" + name).c_str()), name);
    }

    void load_zhuyin() { require(msime_load_zhuyin_dict(session_, (dict_dir_ + "/zhuyin.msd").c_str()), "zhuyin"); }

    void helpcode(const std::string &name) {
        if (name.empty()) {
            msime_set_helpcode(session_, "");
            return;
        }
        require(msime_set_helpcode(session_, (dict_dir_ + "/../helpcode/" + name + ".txt").c_str()), name);
    }

    void begin(const std::string &title, const Options &options) {
        std::printf("## %s\n", title.c_str());
        msime_set_mode(session_, 0);
        msime_set_scheme(session_, options.scheme);
        msime_set_grid(session_, options.grid);
        msime_set_shuangpin(session_, options.shuangpin);
        msime_set_fuzzy(session_, options.fuzzy);
        for (int id = 1; id <= kOptionCount; ++id) {
            const bool off = id == 12 || id == 13;
            msime_set_option(session_, id, off ? 0 : 1);
        }
        msime_set_mode(session_, options.mode);
        msime_set_fixed_time(session_, 2026, 3, 7, 9, 5, 4, 6);
        msime_set_context(session_, "");
        while (msime_user_word_count(session_) > 0) {
            const std::string text = msime_user_word_text(session_, 0);
            msime_user_remove_word(session_, text.c_str());
        }
        while (msime_quick_phrase_count(session_) > 0) {
            const std::string text = msime_quick_phrase_text(session_, 0);
            msime_remove_quick_phrase(session_, text.c_str());
        }
        msime_clear(session_);
    }

    void snapshot(const std::string &op) {
        const int count = msime_candidate_count(session_);
        uint64_t hash = 1469598103934665603ull;
        for (int i = 0; i < count; ++i) {
            mix(hash, msime_candidate_text(session_, i));
            mix(hash, msime_candidate_source(session_, i));
            mix(hash, msime_candidate_annotation(session_, i));
            mix(hash, std::to_string(msime_candidate_consumed(session_, i)));
        }
        std::string line = op + " [" + escape(msime_preedit(session_)) + "|" + escape(msime_raw(session_)) + "] " +
                           std::to_string(count) + " " + hex(hash);
        for (int i = 0; i < count && i < kShownCandidates; ++i) {
            line += " ~ ";
            line += escape(msime_candidate_text(session_, i));
            line += "/";
            line += msime_candidate_source(session_, i);
            line += "/";
            line += msime_candidate_annotation(session_, i);
            line += "/";
            line += std::to_string(msime_candidate_consumed(session_, i));
        }
        std::printf("%s\n", line.c_str());
    }

    void result(const std::string &op, const std::string &value) {
        std::printf("%s => %s\n", op.c_str(), escape(value.c_str()).c_str());
        snapshot(" ");
    }

    void key(char ch) {
        const bool digit = ch >= '0' && ch <= '9';
        const int accepted = digit ? msime_input_digit(session_, ch) : msime_input_letter(session_, ch);
        snapshot(std::string(1, ch) + (accepted ? "" : "!"));
    }

    void type(const std::string &keys) {
        for (char ch : keys) key(ch);
    }

    void enter(const std::string &keys) {
        msime_clear(session_);
        for (char ch : keys) {
            if (ch >= '0' && ch <= '9') {
                if (!msime_input_digit(session_, ch)) msime_input_letter(session_, ch);
            } else {
                msime_input_letter(session_, ch);
            }
        }
        snapshot(escape(keys.c_str()));
    }

    void backspace_all() {
        while (msime_composing(session_)) {
            const int removed = msime_backspace(session_);
            snapshot(removed ? "<" : "<!");
        }
        std::printf("<empty %d\n", msime_backspace(session_));
    }

    void commits(const std::string &keys) {
        msime_clear(session_);
        std::string committed;
        for (char ch : keys) {
            if (msime_input_letter(session_, ch)) committed += msime_key_commit(session_);
        }
        result("commits " + keys, committed);
    }

    void select(int index) { result("select " + std::to_string(index), msime_select(session_, index)); }

    bool select_partial() {
        const int length = static_cast<int>(std::string(msime_raw(session_)).size());
        const int count = msime_candidate_count(session_);
        for (int i = 0; i < count; ++i) {
            if (msime_candidate_consumed(session_, i) < length) {
                select(i);
                return true;
            }
        }
        return false;
    }

    void space() { result("space", msime_space(session_)); }

    void commit_raw() { result("commit_raw", msime_commit_raw(session_)); }

    std::string candidate(int index) const {
        const int count = msime_candidate_count(session_);
        if (count == 0) return {};
        return msime_candidate_text(session_, index < count ? index : count - 1);
    }

    void pin(int index) {
        const std::string text = candidate(index);
        result("pin " + text, std::to_string(msime_pin_candidate(session_, text.c_str())));
    }

    void delete_candidate(int index) {
        const std::string text = candidate(index);
        result("delete " + text, std::to_string(msime_delete_candidate(session_, text.c_str())));
    }

    void punctuation(const std::string &keys) {
        for (char ch : keys) {
            const std::string mark = msime_punctuation(session_, ch);
            const std::string closing = msime_closing_pair(session_, ch);
            std::printf("punct %c => %s %s\n", ch, mark.c_str(), closing.c_str());
        }
    }

    void user_words() {
        std::printf("user");
        const int count = msime_user_word_count(session_);
        for (int i = 0; i < count; ++i) {
            std::printf(" %s:%s:%d", escape(msime_user_word_key(session_, i)).c_str(),
                        msime_user_word_text(session_, i), msime_user_word_weight(session_, i));
        }
        std::printf("\n");
    }

    void add_phrase(const std::string &code, const std::string &text) {
        msime_add_quick_phrase(session_, code.c_str(), text.c_str());
    }

  private:
    static void require(int ok, const std::string &what) {
        if (!ok) {
            std::fprintf(stderr, "cannot load %s\n", what.c_str());
            std::exit(2);
        }
    }

    static std::string escape(const char *text) {
        std::string out;
        for (const char *p = text; *p; ++p) {
            if (*p == ' ')
                out += "_";
            else if (*p == '\n')
                out += "\\n";
            else
                out += *p;
        }
        return out;
    }

    static void mix(uint64_t &hash, const std::string &value) {
        for (unsigned char ch : value) {
            hash ^= ch;
            hash *= 1099511628211ull;
        }
        hash ^= 0xFF;
        hash *= 1099511628211ull;
    }

    static std::string hex(uint64_t value) {
        char buffer[17];
        std::snprintf(buffer, sizeof(buffer), "%016llx", static_cast<unsigned long long>(value));
        return buffer;
    }

    std::string dict_dir_;
    MsimeSession *session_ = nullptr;
};

const char *const kPinyin[] = {
    "nihao",
    "zhongguo",
    "woxiangni",
    "xian",
    "xi'an",
    "nihaoshijie",
    "nh",
    "nhao",
    "nih",
    "zhonghuarenmin",
    "shijie",
    "chuangqianmingyue",
    "makesizhu",
    "women",
    "lvse",
    "nve",
    "jvlv",
    "a",
    "n",
    "zh",
    "zz",
    "i",
    "v",
    "zhang'",
    "'ni",
    "qwrty",
    "beijingtiananmen",
    "wobuzhidaonizaishuoshenme",
    "rq",
    "riqi",
    "date",
    "sj",
    "shijian",
    "time",
    "xq",
    "xingqi",
    "week",
    "day",
    "rqsj",
    "datetime",
    "riqishijian",
    "aixin",
    "weixiao",
    "kaixin",
    "haha",
    "mao",
    "hao",
    "xiexie",
    "hel",
    "hello",
    "v1+2*3",
    "v123",
    "v2^10",
    "v1+",
    "v(4+5)/3",
    "v123.45",
    "vvv",
    "aE",
    "aEK",
    "ayiE",
    "Nihao",
    "NIHAO",
    "Abc",
    "iPhone",
};

const char *const kOptionInputs[] = {
    "nihao",  "nh",    "zhonghuarenmin", "woxiangni", "weixiao", "rq", "aixin",
    "v1+2*3", "Nihao", "women",          "aE",        "hel",     "bq", "si",
};

const char *const kSyllables[][6] = {
    {"ni", "hao"}, {"zhong", "guo"},  {"shi", "jie"}, {"wo", "xiang", "ni"}, {"zhong", "hua", "ren", "min"},
    {"a", "yi"},   {"xian"},          {"an", "quan"}, {"shuang", "pin"},     {"lv", "se"},
    {"er", "qie"}, {"ying", "xiong"},
};

std::vector<std::string> syllables_of(const char *const (&row)[6]) {
    std::vector<std::string> out;
    for (const char *syllable : row) {
        if (syllable) out.emplace_back(syllable);
    }
    return out;
}

std::string shuangpin_keys(int scheme, const std::vector<std::string> &syllables) {
    const auto &profile = msime::shuangpin_profile(static_cast<msime::ShuangpinScheme>(scheme));
    std::string out;
    for (const auto &syllable : syllables) out += msime::shuangpin_encode_syllable(profile, syllable);
    return out;
}

std::string grid_keys(int grid, const std::vector<std::string> &syllables) {
    std::string out;
    for (const auto &syllable : syllables) out += msime::grid_encode(static_cast<msime::KeyGrid>(grid), syllable);
    return out;
}

void operations(Replay &replay, const Options &options, const std::string &first, const std::string &second) {
    replay.begin("type " + first, options);
    replay.type(first);
    replay.backspace_all();

    replay.begin("partial " + second, options);
    replay.enter(second);
    for (int i = 0; i < 4 && msime_composing(replay.session()); ++i) {
        if (!replay.select_partial()) replay.select(0);
    }
    replay.user_words();
    replay.enter(second);

    replay.begin("learn " + first, options);
    replay.enter(first);
    replay.select(2);
    replay.user_words();
    replay.enter(first);
    replay.pin(3);
    replay.enter(first);
    replay.delete_candidate(0);
    replay.enter(first);
    replay.delete_candidate(1);
    replay.select(99);

    replay.begin("space " + first, options);
    replay.space();
    replay.enter(first);
    replay.space();
    replay.enter(first);
    replay.commit_raw();
    replay.commit_raw();
}

void group_quanpin(Replay &replay) {
    const Options base;
    for (const char *input : kPinyin) {
        replay.begin(std::string("each ") + input, base);
        replay.enter(input);
        replay.space();
    }
    operations(replay, base, "shijie", "nihaoshijie");
    operations(replay, base, "zhonghuarenmin", "woxiangni");
    operations(replay, base, "weixiao", "womenshizhongguoren");
    for (const char *input : {"nihaoshijie", "v1+2", "rqsj", "Nihao", "xi'an"}) {
        replay.begin(std::string("type ") + input, base);
        replay.type(input);
        replay.backspace_all();
    }
}

void group_options(Replay &replay) {
    for (int id = 1; id <= kOptionCount; ++id) {
        Options options;
        replay.begin("option " + std::to_string(id), options);
        msime_set_option(replay.session(), id, (id == 12 || id == 13) ? 1 : 0);
        std::printf("get %d\n", msime_get_option(replay.session(), id));
        replay.helpcode("ziranma");
        replay.add_phrase("nh", "quick phrase one");
        replay.add_phrase("zz", "weixiao text");
        for (const char *input : kOptionInputs) replay.enter(input);
        replay.enter("shijie");
        replay.select(1);
        replay.user_words();
        replay.enter("shijie");
        replay.punctuation("(\"");
        replay.space();
        replay.helpcode("");

        Options nine;
        nine.scheme = 2;
        replay.begin("nine option " + std::to_string(id), nine);
        msime_set_option(replay.session(), id, (id == 12 || id == 13) ? 1 : 0);
        replay.enter("64426");
        replay.enter("4663");
        replay.enter("9664486");
    }
    Options base;
    replay.begin("punctuation", base);
    const std::string marks = ",.?!;:()[]\\`$^_\"'<>{}-=+*/@#%&|~a1 ";
    replay.punctuation(marks);
    replay.punctuation("\"\"''<<<>>>>");
    msime_set_option(replay.session(), 12, 1);
    replay.punctuation(marks);
    replay.space();
    msime_set_option(replay.session(), 11, 0);
    replay.punctuation(marks);
    msime_set_option(replay.session(), 12, 0);
    replay.punctuation(marks);
    msime_set_option(replay.session(), 14, 0);
    replay.punctuation("([{<");

    replay.begin("quick phrases", base);
    replay.add_phrase("nh", "quick phrase one");
    replay.add_phrase("nhao", "second");
    replay.add_phrase("", "nihao literal");
    replay.add_phrase("nh", "quick phrase one");
    replay.type("nihao");
    replay.enter("nh");
    replay.select(0);
    replay.user_words();

    replay.begin("user words", base);
    msime_user_add_word(replay.session(), "ni'hao", "custom hello");
    msime_user_add_word(replay.session(), "zhong'guo'ren'min", "custom long");
    msime_user_add_word(replay.session(), "abc", "custom literal");
    msime_user_add_word(replay.session(), "", "custom empty key");
    replay.user_words();
    replay.enter("nihao");
    replay.enter("nh");
    replay.enter("niha");
    replay.enter("zhongguoren");
    replay.enter("zhongguorenmin");
    replay.enter("abc");
    replay.enter("nihaoshijie");

    replay.begin("context and long history", base);
    msime_set_context(replay.session(), "previous text");
    for (int i = 0; i < 6; ++i) {
        replay.enter("zhongguorenmin");
        replay.select(0);
    }
    replay.user_words();
}

void group_fuzzy(Replay &replay) {
    const char *const inputs[] = {"si",       "shi",  "zi",   "ci",      "lan",   "nan",       "fa",   "hu",
                                  "ran",      "lin",  "ling", "sheng",   "xian",  "xiang",     "guan", "guang",
                                  "zhongguo", "sisi", "nih",  "zongguo", "lihao", "woxiangni", "s"};
    std::vector<unsigned> rules;
    for (int bit = 0; bit < 11; ++bit) rules.push_back(1u << bit);
    rules.push_back(0x7FFu);
    for (unsigned rule : rules) {
        Options options;
        options.fuzzy = rule;
        replay.begin("fuzzy " + std::to_string(rule), options);
        for (const char *input : inputs) replay.enter(input);
    }
    for (int scheme : {1, 2}) {
        Options options;
        options.scheme = scheme;
        options.fuzzy = 0x7FFu;
        replay.begin("fuzzy all scheme " + std::to_string(scheme), options);
        for (const auto &row : kSyllables) {
            const auto syllables = syllables_of(row);
            replay.enter(scheme == 1 ? shuangpin_keys(0, syllables) : grid_keys(0, syllables));
        }
    }
}

void group_shuangpin(Replay &replay) {
    for (int scheme = 0; scheme < kShuangpinCount; ++scheme) {
        Options options;
        options.scheme = 1;
        options.shuangpin = scheme;
        replay.begin("shuangpin " + std::to_string(scheme), options);
        for (const auto &row : kSyllables) {
            const std::string keys = shuangpin_keys(scheme, syllables_of(row));
            replay.enter(keys);
            replay.enter(keys.substr(0, keys.size() - 1));
        }
        for (const char *input :
             {"a", "n", "v", "vv", "v1+2", "rq", "weixiao", "Ni", "nihcE", "a;", ";", "'", "qqqq"}) {
            replay.enter(input);
        }
        const std::string first = shuangpin_keys(scheme, {"shi", "jie"});
        const std::string second = shuangpin_keys(scheme, {"ni", "hao", "shi", "jie"});
        operations(replay, options, first, second);
        replay.helpcode("xiaohe");
        replay.begin("shuangpin helpcode " + std::to_string(scheme), options);
        replay.type(shuangpin_keys(scheme, {"a"}) + "EK");
        replay.enter(shuangpin_keys(scheme, {"ni", "hao"}) + "R");
        replay.enter(shuangpin_keys(scheme, {"ni"}) + "R");
        replay.helpcode("");
    }
}

void group_grid(Replay &replay) {
    for (int grid = 0; grid < 3; ++grid) {
        Options options;
        options.scheme = 2;
        options.grid = grid;
        replay.begin("grid " + std::to_string(grid), options);
        for (const auto &row : kSyllables) {
            const std::string keys = grid_keys(grid, syllables_of(row));
            replay.enter(keys);
            replay.enter(keys.substr(0, keys.size() - 1));
        }
        replay.enter(grid_keys(grid, {"hello"}));
        replay.enter(grid_keys(grid, {"wo", "xi", "huan", "zhong", "guo"}));
        const std::string first = grid_keys(grid, {"shi", "jie"});
        const std::string second = grid_keys(grid, {"ni", "hao", "shi", "jie"});
        operations(replay, options, first, second);
        replay.begin("grid keys " + std::to_string(grid), options);
        replay.type(grid == 0 ? "1a'0234" : "a'2zqb");
        replay.backspace_all();
    }
    Options nine;
    nine.scheme = 2;
    replay.begin("nine long", nine);
    replay.enter(std::string(52, '4'));
    replay.enter("64426744543");
    replay.select_partial();
}

void group_wubi(Replay &replay) {
    for (const char *table : {"wubi.dict", "wubi98.dict", "wubixsj.dict"}) {
        const std::string name = table;
        const std::string file = name.substr(0, name.find('.'));
        replay.load_wubi((file == "wubi" ? "wubi86" : file) + ".msd");
        Options options;
        options.scheme = 3;
        replay.begin(std::string("wubi ") + table, options);
        for (const char *input : {"a", "aa", "aaa", "aaaa", "aaad", "g", "gg", "wq", "wqvb", "khlg", "zzzz", "yyyy",
                                  "trnt", "Aa", "v12", "rq", "nihao", "date"}) {
            replay.enter(input);
        }
        operations(replay, options, "wq", "khlg");

        replay.begin(std::string("wubi learn ") + table, options);
        replay.enter("khlg");
        replay.pin(2);
        replay.enter("khlg");
        replay.delete_candidate(0);
        replay.enter("khlg");
        for (const char *input : {"wqvb", "trnt", "date"}) replay.commits(input);
    }
}

void group_zhuyin(Replay &replay) {
    replay.load_zhuyin();
    Options options;
    options.scheme = 4;
    replay.begin("zhuyin", options);
    for (const char *input : {"s",   "su",     "su3",       "su3cl3", "18", "1", "8", "3", "ji3", "rup", "rup4ji3",
                              "5j/", "5j/ek7", "su3cl3a87", "vu84",   "-",  ";", ",", ".", "/",   "qqq", "SU3"}) {
        replay.enter(input);
    }
    operations(replay, options, "su3cl3", "su3cl3a87");
    replay.begin("zhuyin tone space", options);
    replay.type("su");
    replay.space();
    replay.space();
    replay.type("18");
    replay.space();
    replay.space();
    replay.type("su3");
    replay.space();
    replay.space();
    replay.type("su'");
    replay.backspace_all();
}

void group_other(Replay &replay) {
    Options japanese;
    japanese.mode = 2;
    replay.begin("japanese", japanese);
    for (const char *input : {"nihongo", "konnichiwa", "toukyou", "gakkou", "shinbun", "ra-men", "kya", "n", "nn", "q",
                              "kon'ya", "Sakura", "xyz", "a1"}) {
        replay.enter(input);
    }
    operations(replay, japanese, "nihongo", "konnichiwa");

    Options english;
    english.mode = 1;
    replay.begin("english", english);
    for (const char *input : {"h", "he", "hel", "Hel", "HELLO", "xyzzy", "the", "can't", "a", "v1", "rq"}) {
        replay.enter(input);
    }
    operations(replay, english, "hel", "hello");

    Options japanese_nine;
    japanese_nine.mode = 2;
    japanese_nine.scheme = 2;
    replay.begin("japanese over nine key", japanese_nine);
    replay.type("nihon");
    replay.space();
    Options english_zhuyin;
    english_zhuyin.mode = 1;
    english_zhuyin.scheme = 4;
    replay.begin("english over zhuyin", english_zhuyin);
    replay.type("su3");
    replay.space();

    const Options base;
    replay.begin("mode switch keeps composition", base);
    replay.type("nihao");
    msime_set_mode(replay.session(), 1);
    replay.snapshot("to english");
    replay.key('a');
    msime_set_mode(replay.session(), 2);
    replay.snapshot("to japanese");
    replay.key('a');
    msime_set_mode(replay.session(), 0);
    replay.snapshot("to chinese");
    msime_set_scheme(replay.session(), 1);
    replay.snapshot("scheme clears");
}

void group_helpcode(Replay &replay) {
    const Options base;
    for (const char *table : {"ziranma", "xiaohe", "lantian", "shouyou2_0", "shouyouplus", "jiajia"}) {
        replay.helpcode(table);
        replay.begin(std::string("helpcode ") + table, base);
        for (const char *input : {"aE", "aEK", "ayiE", "nihaoR", "nihaoRN", "shijieS", "niR", "liE", "zhongguoK", "aZZ",
                                  "EK", "NiHao", "aEKX", "xianR"}) {
            replay.enter(input);
        }
    }
    replay.helpcode("ziranma");
    replay.begin("helpcode typing", base);
    replay.type("ayiE");
    replay.backspace_all();
    replay.type("aE");
    replay.space();
    replay.type("v1+2");
    replay.backspace_all();
    replay.type("nihaoR");
    replay.commit_raw();
    replay.type("v12");
    replay.backspace_all();
    replay.type("nihaoshijieS");
    replay.select_partial();
    replay.user_words();
    replay.helpcode("");
    replay.begin("helpcode removed", base);
    replay.enter("aE");
}

struct Group {
    const char *name;
    void (*run)(Replay &);
};

const Group kGroups[] = {
    {"quanpin", group_quanpin},     {"options", group_options}, {"fuzzy", group_fuzzy},
    {"shuangpin", group_shuangpin}, {"grid", group_grid},       {"wubi", group_wubi},
    {"zhuyin", group_zhuyin},       {"other", group_other},     {"helpcode", group_helpcode},
};

} // namespace

int main(int argc, char **argv) {
    if (argc == 2 && std::string(argv[1]) == "--list") {
        for (const auto &group : kGroups) std::printf("%s\n", group.name);
        return 0;
    }
    if (argc != 4) {
        std::fprintf(stderr, "usage: replay <group> <dict dir> <scratch user dict>\n");
        return 2;
    }
    for (const auto &group : kGroups) {
        if (std::string(argv[1]) != group.name) continue;
        Replay replay(argv[2], argv[3]);
        group.run(replay);
        return 0;
    }
    std::fprintf(stderr, "unknown group %s\n", argv[1]);
    return 2;
}
