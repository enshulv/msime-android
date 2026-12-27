#include "resources/loaded_tables.h"

#include "msime/resources/latin_words.h"
#include "msime/utf8.h"

#include <algorithm>
#include <atomic>
#include <cstdlib>
#include <fstream>
#include <memory>
#include <mutex>
#include <unordered_map>

namespace msime {

namespace {

std::atomic<const LocalTables *> g_published{nullptr};

const LocalTables &tables() {
    static const LocalTables empty;
    const LocalTables *published = g_published.load();
    return published ? *published : empty;
}

const std::vector<SymbolGroup> &builtin_symbol_groups() {
    static const std::vector<SymbolGroup> groups = {
        {"常用", {"，", "。", "？", "！", "、", "；", "：", "“",  "”",  "‘", "’", "（", "）", "【", "】", "《",
                  "》", "…",  "—",  "·",  "～", "￥", "％", "＋", "－", "×", "÷", "＝", "＃", "＠", "＆", "＊"}},
        {"标点", {"〈", "〉", "「", "」", "『", "』", "〔", "〕", "［", "］", "｛", "｝", "﹏",
                  "﹋", "°",  "℃",  "‰",  "§",  "№",  "※",  "→",  "←",  "↑",  "↓",  "↔",  "↕"}},
        {"数学", {"＋", "－", "×", "÷", "＝", "≠", "≈", "≤", "≥", "＜", "＞", "±", "∓", "∞", "√", "∝",
                  "∠",  "⊥",  "∥", "△", "▲",  "▽", "▼", "○", "●", "◎",  "◇",  "◆", "□", "■", "☆", "★",
                  "∑",  "∏",  "∫", "π", "α",  "β", "γ", "δ", "θ", "λ",  "μ",  "σ", "φ", "ω"}},
        {"序号", {"①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩", "⑪", "⑫", "⑬", "⑭", "⑮", "⑯", "⑰",
                  "⑱", "⑲", "⑳", "⑴", "⑵", "⑶", "⑷", "⑸", "⑹", "⑺", "⑻", "⑼", "⑽", "Ⅰ", "Ⅱ", "Ⅲ", "Ⅳ",
                  "Ⅴ", "Ⅵ", "Ⅶ", "Ⅷ", "Ⅸ", "Ⅹ", "⒈", "⒉", "⒊", "⒋", "⒌", "⒍", "⒎", "⒏", "⒐", "⒑"}},
        {"单位", {"℃",  "℉", "°",  "′",  "″",  "㎜", "㎝", "㎞", "㎡", "㎎", "㎏", "㏄", "㏎",
                  "％", "‰", "㎎", "㎏", "＄", "￥", "€",  "￡", "¥",  "£",  "¢",  "₩",  "₽"}},
        {"箭头", {"←", "↑", "→", "↓", "↔", "↕", "↖", "↗", "↘", "↙", "⇐", "⇑", "⇒", "⇓", "⇔", "⇕",
                  "➔", "➜", "➤", "➢", "➣", "▶", "▷", "◀", "◁", "▲", "▼", "◆", "◇", "★", "☆"}},
        {"假名", {"あ", "い", "う", "え", "お", "か", "き", "く", "け", "こ", "さ", "し", "す", "せ", "そ", "た",
                  "ち", "つ", "て", "と", "な", "に", "ぬ", "ね", "の", "は", "ひ", "ふ", "へ", "ほ", "ま", "み",
                  "む", "め", "も", "や", "ゆ", "よ", "ら", "り", "る", "れ", "ろ", "わ", "を", "ん", "ア", "イ",
                  "ウ", "エ", "オ", "カ", "キ", "ク", "ケ", "コ", "サ", "シ", "ス", "セ", "ソ", "タ", "チ", "ツ",
                  "テ", "ト", "ナ", "ニ", "ヌ", "ネ", "ノ", "ハ", "ヒ", "フ", "ヘ", "ホ", "マ", "ミ", "ム", "メ",
                  "モ", "ヤ", "ユ", "ヨ", "ラ", "リ", "ル", "レ", "ロ", "ワ", "ヲ", "ン"}},
    };
    return groups;
}

bool read_rows(const std::string &path, std::vector<std::vector<std::string>> &rows) {
    std::ifstream in(path);
    if (!in) return false;
    std::string line;
    while (std::getline(in, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty()) continue;
        rows.push_back(split(line, '\t'));
    }
    return !rows.empty();
}

void read_word_list(const std::string &path, std::unordered_set<std::string> &words) {
    std::ifstream in(path);
    std::string line;
    while (std::getline(in, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty() || line.front() == '#') continue;
        words.insert(to_lower_ascii(line));
    }
}

void read_frequencies(const std::string &path, std::unordered_map<std::string, int64_t> &frequencies) {
    std::vector<std::vector<std::string>> rows;
    if (!read_rows(path, rows)) return;
    for (const auto &parts : rows) {
        if (parts.size() < 2 || parts[0].front() == '#') continue;
        frequencies.emplace(parts[0], std::atoll(parts[1].c_str()));
    }
}

} // namespace

std::optional<int64_t> syllable_frequency(const std::string &syllable) {
    const auto &frequencies = tables().syllable_frequencies;
    if (frequencies.empty()) return std::nullopt;
    const auto found = frequencies.find(syllable);
    return found == frequencies.end() ? 1 : found->second;
}

bool is_sensitive_word(const std::string &text) {
    return tables().sensitive_words.count(to_lower_ascii(text)) != 0;
}

void load_local_tables(const std::string &dir) {
    static std::mutex loading;
    const std::lock_guard<std::mutex> lock(loading);
    static std::vector<std::unique_ptr<const LocalTables>> kept_for_readers;
    if (tables().loaded) return;
    auto fresh = std::make_unique<LocalTables>();
    LocalTables &t = *fresh;
    std::string base = dir;
    if (!base.empty() && base.back() != '/' && base.back() != '\\') base.push_back('/');

    t.directory = base;
    load_latin_words(base + "letters.msd");
    read_word_list(base + "sensitive_words.txt", t.sensitive_words);
    read_frequencies(base + "syllable_frequency.tsv", t.syllable_frequencies);
    auto read_tsv = [&](const std::string &name, std::vector<std::vector<std::string>> &rows) {
        return read_rows(base + name, rows);
    };

    std::vector<std::vector<std::string>> rows;
    if (read_tsv("emoji.tsv", rows)) {
        t.emoji_keys.reserve(rows.size());
        for (const auto &parts : rows) {
            if (parts.size() < 2) continue;
            LocalTables::EmojiKey entry;
            entry.key = parts[0];
            entry.emoji = parts[1];
            entry.order = parts.size() >= 3 ? std::atoi(parts[2].c_str()) : 0;
            t.emoji_keys.push_back(std::move(entry));
        }
        std::sort(t.emoji_keys.begin(), t.emoji_keys.end(), [](const auto &a, const auto &b) {
            if (a.key != b.key) return a.key < b.key;
            if (a.order != b.order) return a.order < b.order;
            return a.emoji < b.emoji;
        });
    }
    rows.clear();
    if (read_tsv("emoji_catalog.tsv", rows)) {
        std::unordered_map<std::string, size_t> category_index;
        for (const auto &parts : rows) {
            if (parts.empty() || parts[0].empty()) continue;
            t.emoji_catalog.push_back(parts[0]);
            if (parts.size() >= 2 && !parts[1].empty()) {
                auto found = category_index.find(parts[1]);
                if (found == category_index.end()) {
                    category_index[parts[1]] = t.emoji_category_names.size();
                    t.emoji_category_names.push_back(parts[1]);
                    t.emoji_category_items.emplace_back();
                }
                t.emoji_category_items[category_index[parts[1]]].push_back(parts[0]);
            }
        }
    }
    rows.clear();
    if (read_tsv("kaomoji.tsv", rows)) {
        t.kaomoji_keys.reserve(rows.size());
        for (const auto &parts : rows) {
            if (parts.size() < 2) continue;
            LocalTables::KaomojiKey entry;
            entry.key = parts[0];
            entry.text = parts[1];
            entry.order = parts.size() >= 3 ? std::atoi(parts[2].c_str()) : 0;
            t.kaomoji_keys.push_back(std::move(entry));
        }
        std::sort(t.kaomoji_keys.begin(), t.kaomoji_keys.end(), [](const auto &a, const auto &b) {
            if (a.key != b.key) return a.key < b.key;
            if (a.order != b.order) return a.order < b.order;
            return a.text < b.text;
        });
    }
    rows.clear();
    if (read_tsv("symbols.tsv", rows)) {
        std::vector<std::string> order;
        std::unordered_map<std::string, std::vector<std::string>> grouped;
        for (const auto &parts : rows) {
            if (parts.size() < 2 || parts[0].empty() || parts[1].empty()) continue;
            auto &bucket = grouped[parts[0]];
            if (bucket.empty()) order.push_back(parts[0]);
            bucket.push_back(parts[1]);
        }
        for (const auto &name : order) {
            SymbolGroup group;
            group.name = name;
            group.symbols = std::move(grouped[name]);
            t.symbol_groups.push_back(std::move(group));
        }
    }
    rows.clear();
    if (read_tsv("symbol_codes.tsv", rows)) {
        t.symbol_codes.reserve(rows.size());
        for (auto &parts : rows) {
            if (parts.size() < 2 || parts[0].empty() || parts[1].empty()) continue;
            const bool mixable = parts.size() > 2 && parts[2] == "1";
            t.symbol_codes.push_back({std::move(parts[0]), std::move(parts[1]), mixable});
        }
    }
    t.loaded = !t.emoji_keys.empty() || !t.kaomoji_keys.empty() || !t.symbol_groups.empty();
    if (!t.loaded && !kept_for_readers.empty()) return;
    kept_for_readers.push_back(std::move(fresh));
    g_published.store(kept_for_readers.back().get());
}

const std::vector<LocalTables::Radical> &radical_table() {
    static const std::vector<LocalTables::Radical> radicals = [] {
        std::vector<LocalTables::Radical> out;
        std::vector<std::vector<std::string>> rows;
        if (!read_rows(tables().directory + "radical.tsv", rows)) return out;
        out.reserve(rows.size());
        for (auto &parts : rows) {
            if (parts.size() < 3 || parts[0].empty() || parts[1].empty()) continue;
            std::string readings = parts.size() > 3 ? std::move(parts[3]) : std::string();
            out.push_back({std::move(parts[0]), std::move(parts[1]), std::move(readings)});
        }
        return out;
    }();
    return radicals;
}

bool local_tables_loaded() {
    return tables().loaded;
}

int emoji_category_count() {
    const auto &t = tables();
    return static_cast<int>(t.emoji_category_names.size());
}

std::string emoji_category_name(int index) {
    const auto &t = tables();
    if (index < 0 || index >= static_cast<int>(t.emoji_category_names.size())) return {};
    const std::string &name = t.emoji_category_names[index];
    if (name == "Smileys and emotion") return "表情";
    if (name == "People and body") return "人物";
    if (name == "Animals and nature") return "动物";
    if (name == "Food and drink") return "食物";
    if (name == "Activities") return "活动";
    if (name == "Travel and places") return "旅行";
    if (name == "Objects") return "物品";
    if (name == "Symbols") return "符号";
    if (name == "Flags") return "旗帜";
    return name;
}

std::vector<std::string> emoji_category_items(int index, size_t limit) {
    std::vector<std::string> out;
    const auto &t = tables();
    if (index < 0 || index >= static_cast<int>(t.emoji_category_items.size())) return out;
    const auto &items = t.emoji_category_items[index];
    for (size_t i = 0; i < items.size() && i < limit; ++i) out.push_back(items[i]);
    return out;
}

const std::vector<SymbolGroup> &symbol_groups() {
    const auto &t = tables();
    if (t.loaded && !t.symbol_groups.empty()) return t.symbol_groups;
    return builtin_symbol_groups();
}

const std::vector<EmojiEntry> &emoji_table() {
    static const std::vector<EmojiEntry> table = {
        {"weixiao xiao happy smile 微笑 笑", "😊"},
        {"dx daxiao laugh 大笑", "😄"},
        {"haha 哈哈 笑死", "😂"},
        {"kaixin 开心 高兴", "😃"},
        {"aixin 爱心 喜欢 love", "❤️"},
        {"xihuan 喜欢 heart", "😍"},
        {"qin qinwen kiss 亲亲", "😘"},
        {"tiaoyan 调皮 吐舌", "😜"},
        {"baiyan 白眼", "🙄"},
        {"shui 困 睡觉 sleep", "😴"},
        {"ku 哭 cry 难过", "😭"},
        {"lei 汗 无语", "😅"},
        {"shengqi 生气 angry", "😠"},
        {"haipa 害怕 fear", "😨"},
        {"jingya 惊讶 wow", "😲"},
        {"shai 尴尬", "😳"},
        {"sikao 思考 think", "🤔"},
        {"zan 赞 大拇指 好", "👍"},
        {"cai 踩 差", "👎"},
        {"ok 好的 没问题", "👌"},
        {"pai 鼓掌 clap 掌声", "👏"},
        {"he 握手 handshake", "🤝"},
        {"bi 比心 心", "🫶"},
        {"xiexie 谢谢 thanks", "🙏"},
        {"zaijian 再见 bye", "👋"},
        {"jiayou 加油 努力", "💪"},
        {"guoqing 庆祝 烟花", "🎉"},
        {"liwu 礼物 gift", "🎁"},
        {"hua 花 flower 玫瑰", "🌹"},
        {"kaffe 咖啡 coffee", "☕"},
        {"cha 茶 tea", "🍵"},
        {"fan 饭 吃饭", "🍚"},
        {"mian 面 面条", "🍜"},
        {"pingguo 苹果 apple", "🍎"},
        {"xigua 西瓜", "🍉"},
        {"dangao 蛋糕 cake", "🍰"},
        {"jiu 酒 啤酒 beer", "🍺"},
        {"taiyang 太阳 sun", "☀️"},
        {"yueliang 月亮 moon", "🌙"},
        {"xingxing 星星 star", "⭐"},
        {"yu 雨 rain", "🌧️"},
        {"xue 雪 snow", "❄️"},
        {"yun 云 cloud", "☁️"},
        {"leidian 闪电", "⚡"},
        {"huo 火 fire", "🔥"},
        {"shui 水 water", "💧"},
        {"mao 猫 cat", "🐱"},
        {"gou 狗 dog", "🐶"},
        {"zhu 猪 pig", "🐷"},
        {"xiong 熊 bear", "🐻"},
        {"tu 兔 rabbit", "🐰"},
        {"niao 鸟 bird", "🐦"},
        {"yu 鱼 fish", "🐟"},
        {"che 车 car", "🚗"},
        {"feiji 飞机 plane", "✈️"},
        {"huoche 火车 train", "🚄"},
        {"qian 钱 money", "💰"},
        {"shouji 手机 phone", "📱"},
        {"diannao 电脑 computer", "💻"},
        {"shu 书 book", "📖"},
        {"xin 信 邮件 mail", "📧"},
        {"zhong 钟 时间 clock", "⏰"},
        {"dui 对 正确 check", "✅"},
        {"cuo 错 错误 cross", "❌"},
        {"wen 问号 question", "❓"},
        {"tan 感叹号 exclaim", "❗"},
        {"shang 上 顶 up", "⬆️"},
        {"xia 下 底 down", "⬇️"},
        {"zuo 左 left", "⬅️"},
        {"you 右 right", "➡️"},
        {"lingdang 铃铛 bell", "🔔"},
        {"suo 锁 lock", "🔒"},
        {"yaoshi 钥匙 key", "🔑"},
        {"deng 灯 light", "💡"},
        {"a 啊", "🅰️"},
        {"b 啊", "🅱️"},
    };
    return table;
}

const std::vector<KaomojiEntry> &kaomoji_table() {
    static const std::vector<KaomojiEntry> table = {
        {"kaixin xiao 开心 微笑", "(＾▽＾)"},
        {"daxiao 大笑 哈哈", "(≧▽≦)"},
        {"weixiao 微笑", "(￣▽￣)"},
        {"shy 害羞", "(*/ω＼*)"},
        {"ku 哭 难过", "(T_T)"},
        {"lei 汗 无语", "(；´Д｀)"},
        {"shengqi 生气", "(╬￣皿￣)"},
        {"jingya 惊讶", "(⊙_⊙)"},
        {"yiwen 疑问", "(・_・?)"},
        {"wunai 无奈", "(￣_￣)"},
        {"zan 赞 好", "(￣▽￣)b"},
        {"bi 比心 爱心", "(｡♥‿♥｡)"},
        {"qin 亲亲", "(づ￣ 3￣)づ"},
        {"baobao 抱抱", "(⊂´⌒´⊂)"},
        {"zaijian 再见", "(￣▽￣)ノ"},
        {"jiayou 加油", "(ง •̀_•́)ง"},
        {"meng 萌", "(◕‿◕)"},
        {"deng 等 期待", "(･o･;)"},
        {"shuijiao 睡觉", "(－_－) zzZ"},
        {"mao 猫", "(=^･ω･^=)"},
        {"gou 狗", "(◕ᴥ◕)"},
        {"touxu 头痛", "(>_<)"},
        {"shuai 摔", "(╯°□°）╯︵ ┻━┻"},
        {"he 喝茶", "( ˘▽˘)っ♨"},
    };
    return table;
}

const LocalTables &loaded_tables() {
    return tables();
}

} // namespace msime
