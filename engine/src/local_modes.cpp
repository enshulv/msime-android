#include "msime/local_modes.h"

#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <sstream>
#include <unordered_map>
#include <unordered_set>

namespace msime {

namespace {

struct LocalTables {
    bool loaded = false;
    struct EmojiKey {
        std::string key;
        std::string emoji;
        int order = 0;
    };
    struct KaomojiKey {
        std::string key;
        std::string text;
        int order = 0;
    };
    std::vector<EmojiKey> emoji_keys;
    std::vector<KaomojiKey> kaomoji_keys;
    std::vector<std::string> emoji_catalog;
    std::vector<std::string> emoji_category_names;
    std::vector<std::vector<std::string>> emoji_category_items;
    std::vector<SymbolGroup> symbol_groups;
};

LocalTables &tables() {
    static LocalTables instance;
    return instance;
}

const std::vector<SymbolGroup> &builtin_symbol_groups() {
    static const std::vector<SymbolGroup> groups = {
        {"常用", {"，", "。", "？", "！", "、", "；", "：", "“", "”", "‘", "’", "（", "）", "【", "】", "《", "》",
                  "…", "—", "·", "～", "￥", "％", "＋", "－", "×", "÷", "＝", "＃", "＠", "＆", "＊"}},
        {"标点", {"〈", "〉", "「", "」", "『", "』", "〔", "〕", "［", "］", "｛", "｝", "﹏", "﹋", "°", "℃", "‰",
                  "§", "№", "※", "→", "←", "↑", "↓", "↔", "↕"}},
        {"数学", {"＋", "－", "×", "÷", "＝", "≠", "≈", "≤", "≥", "＜", "＞", "±", "∓", "∞", "√", "∝", "∠", "⊥",
                  "∥", "△", "▲", "▽", "▼", "○", "●", "◎", "◇", "◆", "□", "■", "☆", "★", "∑", "∏", "∫", "π",
                  "α", "β", "γ", "δ", "θ", "λ", "μ", "σ", "φ", "ω"}},
        {"序号", {"①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩", "⑪", "⑫", "⑬", "⑭", "⑮", "⑯", "⑰",
                  "⑱", "⑲", "⑳", "⑴", "⑵", "⑶", "⑷", "⑸", "⑹", "⑺", "⑻", "⑼", "⑽", "Ⅰ", "Ⅱ", "Ⅲ", "Ⅳ",
                  "Ⅴ", "Ⅵ", "Ⅶ", "Ⅷ", "Ⅸ", "Ⅹ", "⒈", "⒉", "⒊", "⒋", "⒌", "⒍", "⒎", "⒏", "⒐", "⒑"}},
        {"单位", {"℃", "℉", "°", "′", "″", "㎜", "㎝", "㎞", "㎡", "㎎", "㎏", "㏄", "㏎", "％", "‰", "㎎", "㎏",
                  "＄", "￥", "€", "￡", "¥", "£", "¢", "₩", "₽"}},
        {"箭头", {"←", "↑", "→", "↓", "↔", "↕", "↖", "↗", "↘", "↙", "⇐", "⇑", "⇒", "⇓", "⇔", "⇕", "➔", "➜",
                  "➤", "➢", "➣", "▶", "▷", "◀", "◁", "▲", "▼", "◆", "◇", "★", "☆"}},
        {"假名", {"あ", "い", "う", "え", "お", "か", "き", "く", "け", "こ", "さ", "し", "す", "せ", "そ", "た",
                  "ち", "つ", "て", "と", "な", "に", "ぬ", "ね", "の", "は", "ひ", "ふ", "へ", "ほ", "ま", "み",
                  "む", "め", "も", "や", "ゆ", "よ", "ら", "り", "る", "れ", "ろ", "わ", "を", "ん", "ア", "イ",
                  "ウ", "エ", "オ", "カ", "キ", "ク", "ケ", "コ", "サ", "シ", "ス", "セ", "ソ", "タ", "チ", "ツ",
                  "テ", "ト", "ナ", "ニ", "ヌ", "ネ", "ノ", "ハ", "ヒ", "フ", "ヘ", "ホ", "マ", "ミ", "ム", "メ",
                  "モ", "ヤ", "ユ", "ヨ", "ラ", "リ", "ル", "レ", "ロ", "ワ", "ヲ", "ン"}},
    };
    return groups;
}

} // namespace

void load_local_tables(const std::string &dir) {
    LocalTables &t = tables();
    if (t.loaded) return;
    std::string base = dir;
    if (!base.empty() && base.back() != '/' && base.back() != '\\') base.push_back('/');

    auto read_tsv = [&](const std::string &name, std::vector<std::vector<std::string>> &rows) {
        std::ifstream in(base + name);
        if (!in) return false;
        std::string line;
        while (std::getline(in, line)) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (line.empty()) continue;
            rows.push_back(split(line, '\t'));
        }
        return !rows.empty();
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
    t.loaded = !t.emoji_keys.empty() || !t.kaomoji_keys.empty() || !t.symbol_groups.empty();
}

bool local_tables_loaded() { return tables().loaded; }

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
        {"weixiao xiao happy smile 微笑 笑", "😊"}, {"dx daxiao laugh 大笑", "😄"},
        {"haha 哈哈 笑死", "😂"},        {"kaixin 开心 高兴", "😃"},
        {"aixin 爱心 喜欢 love", "❤️"}, {"xihuan 喜欢 heart", "😍"},
        {"qin qinwen kiss 亲亲", "😘"},  {"tiaoyan 调皮 吐舌", "😜"},
        {"baiyan 白眼", "🙄"},           {"shui 困 睡觉 sleep", "😴"},
        {"ku 哭 cry 难过", "😭"},        {"lei 汗 无语", "😅"},
        {"shengqi 生气 angry", "😠"},    {"haipa 害怕 fear", "😨"},
        {"jingya 惊讶 wow", "😲"},       {"shai 尴尬", "😳"},
        {"sikao 思考 think", "🤔"},      {"zan 赞 大拇指 好", "👍"},
        {"cai 踩 差", "👎"},             {"ok 好的 没问题", "👌"},
        {"pai 鼓掌 clap 掌声", "👏"},    {"he 握手 handshake", "🤝"},
        {"bi 比心 心", "🫶"},            {"xiexie 谢谢 thanks", "🙏"},
        {"zaijian 再见 bye", "👋"},      {"jiayou 加油 努力", "💪"},
        {"guoqing 庆祝 烟花", "🎉"},     {"liwu 礼物 gift", "🎁"},
        {"hua 花 flower 玫瑰", "🌹"},    {"kaffe 咖啡 coffee", "☕"},
        {"cha 茶 tea", "🍵"},            {"fan 饭 吃饭", "🍚"},
        {"mian 面 面条", "🍜"},          {"pingguo 苹果 apple", "🍎"},
        {"xigua 西瓜", "🍉"},            {"dangao 蛋糕 cake", "🍰"},
        {"jiu 酒 啤酒 beer", "🍺"},      {"taiyang 太阳 sun", "☀️"},
        {"yueliang 月亮 moon", "🌙"},    {"xingxing 星星 star", "⭐"},
        {"yu 雨 rain", "🌧️"},           {"xue 雪 snow", "❄️"},
        {"yun 云 cloud", "☁️"},          {"leidian 闪电", "⚡"},
        {"huo 火 fire", "🔥"},           {"shui 水 water", "💧"},
        {"mao 猫 cat", "🐱"},            {"gou 狗 dog", "🐶"},
        {"zhu 猪 pig", "🐷"},            {"xiong 熊 bear", "🐻"},
        {"tu 兔 rabbit", "🐰"},          {"niao 鸟 bird", "🐦"},
        {"yu 鱼 fish", "🐟"},            {"che 车 car", "🚗"},
        {"feiji 飞机 plane", "✈️"},      {"huoche 火车 train", "🚄"},
        {"qian 钱 money", "💰"},         {"shouji 手机 phone", "📱"},
        {"diannao 电脑 computer", "💻"}, {"shu 书 book", "📖"},
        {"xin 信 邮件 mail", "📧"},      {"zhong 钟 时间 clock", "⏰"},
        {"dui 对 正确 check", "✅"},     {"cuo 错 错误 cross", "❌"},
        {"wen 问号 question", "❓"},     {"tan 感叹号 exclaim", "❗"},
        {"shang 上 顶 up", "⬆️"},       {"xia 下 底 down", "⬇️"},
        {"zuo 左 left", "⬅️"},          {"you 右 right", "➡️"},
        {"lingdang 铃铛 bell", "🔔"},    {"suo 锁 lock", "🔒"},
        {"yaoshi 钥匙 key", "🔑"},       {"deng 灯 light", "💡"},
        {"a 啊", "🅰️"},                 {"b 啊", "🅱️"},
    };
    return table;
}

const std::vector<KaomojiEntry> &kaomoji_table() {
    static const std::vector<KaomojiEntry> table = {
        {"kaixin xiao 开心 微笑", "(＾▽＾)"}, {"daxiao 大笑 哈哈", "(≧▽≦)"},
        {"weixiao 微笑", "(￣▽￣)"},         {"shy 害羞", "(*/ω＼*)"},
        {"ku 哭 难过", "(T_T)"},             {"lei 汗 无语", "(；´Д｀)"},
        {"shengqi 生气", "(╬￣皿￣)"},       {"jingya 惊讶", "(⊙_⊙)"},
        {"yiwen 疑问", "(・_・?)"},           {"wunai 无奈", "(￣_￣)"},
        {"zan 赞 好", "(￣▽￣)b"},           {"bi 比心 爱心", "(｡♥‿♥｡)"},
        {"qin 亲亲", "(づ￣ 3￣)づ"},         {"baobao 抱抱", "(⊂´⌒´⊂)"},
        {"zaijian 再见", "(￣▽￣)ノ"},       {"jiayou 加油", "(ง •̀_•́)ง"},
        {"meng 萌", "(◕‿◕)"},                {"deng 等 期待", "(･o･;)"},
        {"shuijiao 睡觉", "(－_－) zzZ"},     {"mao 猫", "(=^･ω･^=)"},
        {"gou 狗", "(◕ᴥ◕)"},                  {"touxu 头痛", "(>_<)"},
        {"shuai 摔", "(╯°□°）╯︵ ┻━┻"},      {"he 喝茶", "( ˘▽˘)っ♨"},
    };
    return table;
}

namespace {
bool keyword_matches(const char *keywords, const std::string &query) {
    if (query.empty()) return false;
    std::istringstream stream(keywords);
    std::string token;
    const bool query_is_ascii = static_cast<unsigned char>(query[0]) < 0x80;
    while (stream >> token) {
        if (token == query) return true;
        // Chinese keyword: substring match (e.g. "微笑" matches "微笑").
        if (!query_is_ascii && token.find(query) != std::string::npos) return true;
    }
    return false;
}
} // namespace

std::vector<LocalCandidate> query_symbols(const std::string &keyword, size_t limit) {
    std::vector<LocalCandidate> out;
    if (keyword.empty()) return out;
    for (const auto &group : symbol_groups()) {
        for (const auto &symbol : group.symbols) {
            if (out.size() >= limit) return out;
            out.push_back({symbol, group.name});
        }
    }
    return out;
}

std::vector<LocalCandidate> query_emoji(const std::string &keyword, size_t limit) {
    std::vector<LocalCandidate> out;
    const auto &t = tables();
    if (t.loaded && !t.emoji_keys.empty()) {
        if (keyword.empty()) {
            for (const auto &emoji : t.emoji_catalog) {
                out.push_back({emoji, ""});
                if (out.size() >= limit) return out;
            }
            return out;
        }
        const std::string query = to_lower_ascii(keyword);
        std::unordered_set<std::string> seen;
        // Pass 1: exact keyword (pinyin or hanzi keyword), Pass 2: prefix.
        for (int pass = 0; pass < 2 && out.size() < limit; ++pass) {
            for (const auto &entry : t.emoji_keys) {
                bool match = pass == 0 ? entry.key == query
                                       : (query.size() >= 2 && starts_with(entry.key, query));
                if (!match) continue;
                if (!seen.insert(entry.emoji).second) continue;
                out.push_back({entry.emoji, ""});
                if (out.size() >= limit) return out;
            }
        }
        if (!out.empty()) return out;
    }
    for (const auto &entry : emoji_table()) {
        if (keyword.empty() || keyword_matches(entry.keywords, keyword)) {
            out.push_back({entry.emoji, ""});
            if (out.size() >= limit) break;
        }
    }
    return out;
}

std::vector<LocalCandidate> query_kaomoji(const std::string &keyword, size_t limit) {
    std::vector<LocalCandidate> out;
    const auto &t = tables();
    if (t.loaded && !t.kaomoji_keys.empty() && !keyword.empty()) {
        const std::string query = to_lower_ascii(keyword);
        std::unordered_set<std::string> seen;
        for (int pass = 0; pass < 2 && out.size() < limit; ++pass) {
            for (const auto &entry : t.kaomoji_keys) {
                bool match = pass == 0 ? entry.key == query
                                       : (query.size() >= 2 && starts_with(entry.key, query));
                if (!match) continue;
                if (!seen.insert(entry.text).second) continue;
                out.push_back({entry.text, ""});
                if (out.size() >= limit) return out;
            }
        }
        if (!out.empty()) return out;
    }
    for (const auto &entry : kaomoji_table()) {
        if (keyword.empty() || keyword_matches(entry.keywords, keyword)) {
            out.push_back({entry.text, ""});
            if (out.size() >= limit) break;
        }
    }
    return out;
}

LocalDateTime local_now() {
    LocalDateTime dt;
    std::time_t now = std::time(nullptr);
    std::tm tm{};
#if defined(_WIN32)
    localtime_s(&tm, &now);
#else
    localtime_r(&now, &tm);
#endif
    dt.year = tm.tm_year + 1900;
    dt.month = tm.tm_mon + 1;
    dt.day = tm.tm_mday;
    dt.hour = tm.tm_hour;
    dt.minute = tm.tm_min;
    dt.second = tm.tm_sec;
    dt.weekday = tm.tm_wday;
    return dt;
}

static std::string pad2(int v) {
    char buf[8];
    std::snprintf(buf, sizeof(buf), "%02d", v);
    return buf;
}

std::vector<LocalCandidate> query_date_time(const std::string &keyword, const LocalDateTime &now) {
    static const char *weekdays[] = {"星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"};
    static const char *short_weekdays[] = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
    static const char *en_weekdays[] = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
    static const char *en_full_weekdays[] = {"Sunday", "Monday", "Tuesday", "Wednesday",
                                             "Thursday", "Friday", "Saturday"};
    int wd = std::max(0, std::min(6, now.weekday));
    std::string date = std::to_string(now.year) + "-" + pad2(now.month) + "-" + pad2(now.day);
    std::string cn_date = std::to_string(now.year) + "年" + std::to_string(now.month) + "月" +
                          std::to_string(now.day) + "日";
    std::string time = pad2(now.hour) + ":" + pad2(now.minute);
    std::string time_sec = time + ":" + pad2(now.second);
    std::vector<LocalCandidate> out;
    if (keyword == "rq" || keyword == "riqi" || keyword == "date") {
        out.push_back({date, "日期"});
        out.push_back({cn_date, "日期"});
        out.push_back({std::to_string(now.year) + "/" + std::to_string(now.month) + "/" + std::to_string(now.day),
                       "日期"});
    } else if (keyword == "sj" || keyword == "shijian" || keyword == "time") {
        out.push_back({time, "时间"});
        out.push_back({time_sec, "时间"});
        out.push_back({std::to_string(now.hour) + "点" + pad2(now.minute) + "分", "时间"});
    } else if (keyword == "xq" || keyword == "xingqi" || keyword == "week" || keyword == "day") {
        out.push_back({weekdays[wd], "星期"});
        out.push_back({short_weekdays[wd], "星期"});
        out.push_back({en_weekdays[wd], "星期"});
        out.push_back({en_full_weekdays[wd], "星期"});
    } else if (keyword == "rqsj" || keyword == "sjrq" || keyword == "riqishijian" ||
               keyword == "shijianriqi" || keyword == "datetime") {
        out.push_back({date + " " + time, "日期时间"});
        out.push_back({cn_date + " " + time, "日期时间"});
        out.push_back({date + " " + time_sec, "日期时间"});
    }
    return out;
}

void QuickPhrases::add(const std::string &code, const std::string &text) {
    for (auto &phrase : phrases_) {
        if (phrase.text == text) {
            phrase.code = code;
            return;
        }
    }
    phrases_.push_back({code, text});
}

bool QuickPhrases::remove(const std::string &text) {
    size_t before = phrases_.size();
    phrases_.erase(std::remove_if(phrases_.begin(), phrases_.end(),
                                  [&](const QuickPhrase &p) { return p.text == text; }),
                   phrases_.end());
    return phrases_.size() != before;
}

std::vector<LocalCandidate> QuickPhrases::query(const std::string &code, size_t limit) const {
    std::vector<LocalCandidate> out;
    if (code.empty()) return out;
    for (const auto &phrase : phrases_) {
        if (starts_with(phrase.code, code) || starts_with(phrase.text, code)) {
            out.push_back({phrase.text, "快捷短语"});
            if (out.size() >= limit) break;
        }
    }
    return out;
}

std::string chinese_number(int64_t value) {
    static const char *digits[] = {"零", "一", "二", "三", "四", "五", "六", "七", "八", "九"};
    static const char *units[] = {"", "十", "百", "千", "万", "十", "百", "千", "亿"};
    if (value == 0) return "零";
    bool negative = value < 0;
    uint64_t v = negative ? static_cast<uint64_t>(-value) : static_cast<uint64_t>(value);
    std::string out;
    std::vector<int> parts;
    while (v > 0) {
        parts.push_back(static_cast<int>(v % 10));
        v /= 10;
    }
    bool need_zero = false;
    for (int i = static_cast<int>(parts.size()) - 1; i >= 0; --i) {
        int d = parts[i];
        if (d == 0) {
            need_zero = true;
            // 万/亿 section boundary: keep the unit even after zeros
            if (i == 4 || i == 8) {
                if (!out.empty()) {
                    out += units[i];
                    need_zero = false;
                }
            }
            continue;
        }
        if (need_zero && !out.empty()) out += "零";
        need_zero = false;
        out += digits[d];
        out += units[i];
    }
    if (negative) out = "负" + out;
    return out;
}

std::string financial_number(int64_t value) {
    static const char *digits[] = {"零", "壹", "贰", "叁", "肆", "伍", "陆", "柒", "捌", "玖"};
    static const char *units[] = {"", "拾", "佰", "仟", "万", "拾", "佰", "仟", "亿"};
    if (value == 0) return "零";
    uint64_t v = static_cast<uint64_t>(value);
    std::vector<int> parts;
    while (v > 0) {
        parts.push_back(static_cast<int>(v % 10));
        v /= 10;
    }
    std::string out;
    bool need_zero = false;
    for (int i = static_cast<int>(parts.size()) - 1; i >= 0; --i) {
        int d = parts[i];
        if (d == 0) {
            need_zero = true;
            continue;
        }
        if (need_zero && !out.empty()) out += "零";
        need_zero = false;
        out += digits[d];
        out += units[i];
    }
    return out;
}

namespace {

class ExprParser {
  public:
    explicit ExprParser(const std::string &text) : text_(text) {}
    bool parse(double *out) {
        skip();
        if (pos_ >= text_.size()) return false;
        double value = expr();
        skip();
        if (pos_ != text_.size() || !ok_) return false;
        *out = value;
        return true;
    }

  private:
    void skip() {
        while (pos_ < text_.size() && text_[pos_] == ' ') ++pos_;
    }
    char peek() {
        skip();
        return pos_ < text_.size() ? text_[pos_] : '\0';
    }
    bool eat(char ch) {
        if (peek() == ch) {
            ++pos_;
            return true;
        }
        return false;
    }
    double expr() {
        double value = term();
        while (ok_) {
            char c = peek();
            if (c == '+') {
                ++pos_;
                value += term();
            } else if (c == '-') {
                ++pos_;
                value -= term();
            } else {
                break;
            }
        }
        return value;
    }
    double term() {
        double value = factor();
        while (ok_) {
            char c = peek();
            if (c == '*') {
                ++pos_;
                value *= factor();
            } else if (c == '/') {
                ++pos_;
                double rhs = factor();
                if (rhs == 0) {
                    ok_ = false;
                    return 0;
                }
                value /= rhs;
            } else if (c == '%') {
                ++pos_;
                double rhs = factor();
                if (rhs == 0) {
                    ok_ = false;
                    return 0;
                }
                value = std::fmod(value, rhs);
            } else {
                break;
            }
        }
        return value;
    }
    double factor() {
        double base = unary();
        if (eat('^')) {
            double exponent = factor();
            return std::pow(base, exponent);
        }
        return base;
    }
    double unary() {
        char c = peek();
        if (c == '-') {
            ++pos_;
            return -unary();
        }
        if (c == '+') {
            ++pos_;
            return unary();
        }
        return primary();
    }
    double primary() {
        if (eat('(')) {
            double value = expr();
            if (!eat(')')) ok_ = false;
            return value;
        }
        size_t start = pos_;
        bool has_digit = false;
        while (pos_ < text_.size() && (std::isdigit(static_cast<unsigned char>(text_[pos_])) || text_[pos_] == '.')) {
            if (std::isdigit(static_cast<unsigned char>(text_[pos_]))) has_digit = true;
            ++pos_;
        }
        if (!has_digit) {
            ok_ = false;
            return 0;
        }
        return std::atof(text_.substr(start, pos_ - start).c_str());
    }

    const std::string &text_;
    size_t pos_ = 0;
    bool ok_ = true;
};

std::string format_number(double value) {
    if (std::isfinite(value) && std::fabs(value - std::round(value)) < 1e-9 && std::fabs(value) < 1e15) {
        char buf[64];
        std::snprintf(buf, sizeof(buf), "%lld", static_cast<long long>(std::llround(value)));
        return buf;
    }
    char buf[64];
    std::snprintf(buf, sizeof(buf), "%.10g", value);
    return buf;
}

} // namespace

bool evaluate_expression(const std::string &expr, double *result, std::string *formatted) {
    if (expr.empty()) return false;
    ExprParser parser(expr);
    double value = 0;
    if (!parser.parse(&value)) return false;
    if (result) *result = value;
    if (formatted) *formatted = format_number(value);
    return true;
}

std::vector<LocalCandidate> query_v_mode(const std::string &input_after_v) {
    std::vector<LocalCandidate> out;
    if (input_after_v.empty()) return out;
    std::string expr = input_after_v;
    // Replace common Chinese/full-width operators.
    std::string normalized;
    for (size_t i = 0; i < expr.size();) {
        size_t pos = i;
        uint32_t cp = utf8_next(expr, pos);
        if (cp == 0xFF0B) normalized += '+';
        else if (cp == 0xFF0D || cp == 0x2212) normalized += '-';
        else if (cp == 0xD7 || cp == '*') normalized += '*';
        else if (cp == 0xF7) normalized += '/';
        else if (cp == 0xFF08) normalized += '(';
        else if (cp == 0xFF09) normalized += ')';
        else if (cp < 0x80) normalized += static_cast<char>(cp);
        else {
            normalized.clear();
            break;
        }
        i = pos;
    }
    double value = 0;
    std::string formatted;
    if (!normalized.empty() && evaluate_expression(normalized, &value, &formatted)) {
        out.push_back({formatted, "计算"});
        if (value == std::floor(value) && std::fabs(value) < 1e15) {
            int64_t iv = static_cast<int64_t>(value);
            out.push_back({chinese_number(iv), "中文数字"});
            out.push_back({financial_number(iv), "大写数字"});
        }
        return out;
    }
    // Pure digits -> number conversions.
    bool all_digits = true;
    for (char ch : input_after_v) {
        if (!std::isdigit(static_cast<unsigned char>(ch)) && ch != '.') all_digits = false;
    }
    if (all_digits) {
        std::string int_part = input_after_v.substr(0, input_after_v.find('.'));
        if (!int_part.empty() && int_part.size() <= 9) {
            int64_t iv = std::atoll(int_part.c_str());
            out.push_back({chinese_number(iv), "中文数字"});
            out.push_back({financial_number(iv), "大写数字"});
        }
    }
    return out;
}

} // namespace msime
