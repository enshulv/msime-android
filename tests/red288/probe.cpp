#include "msime/capi.h"
#include "msime/capi/language_model.h"
#include "msime/capi/dictionary.h"
#include "msime/neural/neural.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <map>
#include <random>
#include <sstream>
#include <string>
#include <vector>
using Clock = std::chrono::steady_clock;
static std::string dict, tag;
static std::vector<std::pair<std::string, int>> defaults;
static double ms(Clock::time_point a) { return std::chrono::duration<double, std::milli>(Clock::now() - a).count(); }
static MsimeSession *open(const std::string &user, bool model) {
    MsimeSession *s = msime_create();
    if (!msime_init(s, (dict + "/pinyin.msd").c_str(), (dict + "/english.msd").c_str(), user.c_str())) { puts("INIT FAIL"); exit(2); }
    msime_set_scheme(s, 0);
    for (auto &o : defaults) msime_set_option_by_key(s, o.first.c_str(), o.second);
    if (model) { auto *m = msime_language_model_open((dict + "/../model/sc.lm").c_str()); if (!m) { puts("NO MODEL"); exit(2); } msime_set_language_model(s, m); }
    return s;
}
static void place(char c, double &x, double &y) {
    const char *rows[] = {"qwertyuiop", "asdfghjkl", "zxcvbnm"}; const double ind[] = {0, 0.5, 1.5};
    for (int r = 0; r < 3; ++r) if (const char *p = strchr(rows[r], c)) { x = ind[r] + (p - rows[r]); y = 1.45 * r; return; }
    x = y = 0;
}
static void land(MsimeSession *s, char c, double dx, double dy) {
    if (c < 'a' || c > 'z') return;
    double x, y; place(c, x, y); x += dx; y += dy;
    double own = dx * dx + dy * dy; std::vector<std::pair<double, char>> o;
    for (char k = 'a'; k <= 'z'; ++k) if (k != c) { double a, b; place(k, a, b); o.push_back({(a - x) * (a - x) + (b - y) * (b - y), k}); }
    std::sort(o.begin(), o.end());
    for (int i = 0; i < 3; ++i) { double odds = 100 * std::exp(-(o[i].first - own) / (2 * .36 * .36)); msime_land_next_letter(s, o[i].second, std::min(100, (int)std::lround(odds))); }
}
static char digit_of(char c) { return "22233344455566677778889999"[c - 'a']; }
static std::string tops(MsimeSession *s, int n) { std::string o; for (int i = 0; i < n && i < msime_candidate_count(s); ++i) { if (i) o += "|"; o += msime_candidate_text(s, i); } return o; }
static double type(MsimeSession *s, const std::string &keys, int touch, std::mt19937 &r, bool nine = false) {
    std::normal_distribution<double> d(0, touch ? 0.15 * touch : 1); double worst = 0;
    for (char c : keys) {
        if (touch) { double dx = std::clamp(d(r), -.45, .45), dy = std::clamp(d(r), -.6, .6); land(s, c, dx, dy); }
        auto t = Clock::now();
        if (nine) { if (c >= 'a' && c <= 'z') msime_input_digit(s, digit_of(c)); } else msime_input_letter(s, c);
        if (msime_candidate_count(s)) msime_candidate_text(s, 0);
        worst = std::max(worst, ms(t));
    }
    return worst;
}
static void configure(MsimeSession *s, const std::string &cfg) {
    auto set = [&](const char *k, int v) { if (!msime_set_option_by_key(s, k, v)) printf("BADKEY %s\n", k); };
    if (cfg == "fuzzy") msime_set_fuzzy(s, 0xffffffffu);
    if (cfg == "noneighbor") set("quanpin.autocorrect_neighbor", 0);
    if (cfg == "noomit") { set("quanpin.autocorrect_insertion", 0); set("quanpin.autocorrect_deletion", 0); }
    if (cfg == "allomit") { set("quanpin.autocorrect_insertion", 1); set("quanpin.autocorrect_deletion", 1); }
    if (cfg == "nojianpin") set("android.jianpin", 0);
    if (cfg == "shuangpin") msime_set_scheme(s, 1);
    if (cfg == "nine") msime_set_scheme(s, 2);
    if (cfg == "wubi") msime_set_scheme(s, 3);
}
static void cases(const char *path) {
    std::ifstream f(path); std::string line; std::map<std::string, MsimeSession *> open_;
    while (std::getline(f, line)) {
        std::istringstream in(line); std::string cat, cfg, keys, want;
        std::getline(in, cat, '\t'); std::getline(in, cfg, '\t'); std::getline(in, keys, '\t'); std::getline(in, want, '\t');
        auto &s = open_[cfg]; if (!s) { s = open("", cfg != "nomodel"); configure(s, cfg); }
        for (int touch = 0; touch < 3; ++touch) {
            std::mt19937 r((unsigned)std::hash<std::string>()(keys) + touch);
            msime_clear(s); const double w = type(s, keys, touch, r, cfg == "nine");
            printf("%s\t%d\t%s\t%s\t%s\t%s\t%.1f\n", cat.c_str(), touch, keys.c_str(), want.c_str(), tops(s, 5).c_str(), std::string(msime_preedit(s)).c_str(), w);
        }
    }
}
static std::vector<std::string> load_long() {
    std::ifstream f(MSIME_ROOT "/tests/typing/sentences.tsv"); std::string l; std::vector<std::string> v;
    while (std::getline(f, l)) v.push_back(l.substr(0, l.find('\t')));
    return v;
}
static long rss() { std::ifstream f("/proc/self/statm"); long a, b; f >> a >> b; return b * 4; }
struct Lat { std::string name; std::vector<double> t; std::string worst; double w = 0;
    void add(double v, const std::string &at) { t.push_back(v); if (v > w) { w = v; worst = at; } }
    void print() { std::sort(t.begin(), t.end()); printf("PERF %-22s n=%zu p50=%.2f p95=%.2f p99=%.2f max=%.2f at %s\n", name.c_str(), t.size(), t[t.size()/2], t[t.size()*95/100], t[t.size()*99/100], w, worst.c_str()); } };
static void perf(bool model) {
    auto s = open("", model); auto sent = load_long(); std::mt19937 r(9);
    printf("model=%d rss0=%ldKB\n", model, rss());
    auto key = [&](char c, Lat &l, const std::string &at, bool touch) { if (touch) { std::normal_distribution<double> d(0, .25); land(s, c, std::clamp(d(r), -.45, .45), std::clamp(d(r), -.6, .6)); } auto t = Clock::now(); msime_input_letter(s, c); if (msime_candidate_count(s)) msime_candidate_text(s, 0); l.add(ms(t), at); };
    std::vector<std::string> longs;
    for (size_t i = 0; i + 4 < sent.size() && longs.size() < 25; i += 4) { std::string k = sent[i] + sent[i+1] + sent[i+2] + sent[i+3] + sent[i+2]; longs.push_back(k.substr(0, 64)); }
    for (int touch = 0; touch < 2; ++touch) {
        const std::string t = touch ? "-touch" : "";
        Lat clean{"clean64" + t, {}, {}, 0}; for (auto &k : longs) { msime_clear(s); std::string a; for (char c : k) { a += c; key(c, clean, a, touch); } } clean.print();
        Lat bad{"slips64" + t, {}, {}, 0}; for (auto &k : longs) { msime_clear(s); std::string a; for (size_t i = 0; i < k.size(); ++i) { char c = k[i]; if (r() % 7 == 0) c = 'a' + r() % 26; a += c; key(c, bad, a, touch); } } bad.print();
        Lat late{"late-break" + t, {}, {}, 0}; for (auto &k : longs) for (int n : {40, 50, 60}) { msime_clear(s); std::string a; for (char c : k.substr(0, n)) { a += c; Lat x{"", {}, {}, 0}; key(c, x, a, touch); } for (char c : std::string("rtgu")) { a += c; key(c, late, a, touch); } } late.print();
        Lat del{"backspace" + t, {}, {}, 0}; for (auto &k : longs) { msime_clear(s); std::string a; Lat x{"", {}, {}, 0}; for (size_t i = 0; i < k.size(); ++i) { char c = i % 9 == 5 ? 't' : k[i]; a += c; key(c, x, a, touch); } while (msime_composing(s) && !a.empty()) { auto t0 = Clock::now(); if (!msime_backspace(s)) break; if (msime_candidate_count(s)) msime_candidate_text(s, 0); a.pop_back(); del.add(ms(t0), a); } } del.print();
        Lat rnd{"random64" + t, {}, {}, 0}; for (int i = 0; i < 40; ++i) { msime_clear(s); std::string a; for (int j = 0; j < 64; ++j) { char c = 'a' + r() % 26; a += c; key(c, rnd, a, touch); } } rnd.print();
        Lat same{"same-letter" + t, {}, {}, 0}; for (char c = 'a'; c <= 'z'; ++c) { msime_clear(s); std::string a; for (int j = 0; j < 70; ++j) { a += c; key(c, same, a, touch); } } same.print();
        Lat vow{"a-n-mix" + t, {}, {}, 0}; for (const char *unit : {"an", "ang", "gan", "xian", "nian", "tr", "iu", "ert", "gua", "zhr"}) { msime_clear(s); std::string a; while (a.size() < 64) for (const char *p = unit; *p; ++p) { a += *p; key(*p, vow, a, touch); } } vow.print();
        printf("rss=%ldKB\n", rss());
    }
}
static void crash(unsigned seed, int n) {
    auto s = open("", true); std::mt19937 r(seed); auto sent = load_long(); long ops = 0;
    for (int i = 0; i < n; ++i) {
        msime_clear(s); std::string k = sent[r() % sent.size()]; if (r() % 3 == 0) k += sent[r() % sent.size()] + sent[r() % sent.size()];
        for (size_t j = 0; j < k.size(); ++j) {
            const unsigned d = r() % 30; char c = d < 3 ? 'a' + r() % 26 : d == 3 ? '\'' : k[j];
            if (d == 4) continue;
            if (r() % 2) for (int q = r() % 5; q > 0; --q) msime_land_next_letter(s, (char)(r() % 20 ? 'a' + r() % 26 : r() % 256), (int)(r() % 140) - 20);
            msime_input_letter(s, c); ++ops;
            if (d == 5) for (int q = r() % 12; q >= 0; --q) msime_backspace(s);
            if (d == 6) { int sch = r() % 4; msime_set_scheme(s, sch); msime_set_scheme(s, 0); }
            if (d == 7 && msime_candidate_count(s)) msime_select(s, r() % msime_candidate_count(s));
            if (d == 8 && r() % 10 == 0) msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", r() % 2);
            if (msime_candidate_count(s)) { int c0 = r() % msime_candidate_count(s); msime_candidate_text(s, c0); int u = msime_candidate_consumed(s, c0); if (u < 0 || u > 400) printf("BAD CONSUMED %d\n", u); }
            const std::string raw = msime_raw(s); const std::string pre = msime_preedit(s); (void)raw; (void)pre;
        }
    }
    printf("CRASH ok ops=%ld rss=%ldKB\n", ops, rss());
}
static std::string everything(MsimeSession *s, const std::string &k) { msime_clear(s); for (char c : k) msime_input_letter(s, c); return std::string(msime_preedit(s)) + " => " + tops(s, 40); }
static void cache(unsigned seed, int rounds) {
    namespace fs = std::filesystem; const std::string base = "cache-" + tag + std::to_string(seed); fs::remove_all(base);
    std::mt19937 r(seed); const char *keys[] = {"tinhduodr", "zhrnhtidhang", "lushngyoudianduche", "qocuwobang", "zhangwqianlaile", "woqushndrzhen", "kuaidianlsile", "xiangmjindu", "mingtianxswukaihui", "blorgmtiank"};
    struct W { const char *k, *t; } words[] = {{"ting'duo'de", "汀舵嘚"}, {"zheng'ti'shang", "郑蹄伤"}, {"lu'shang'you", "鹿殇游"}, {"xiang'mu'jin", "象墓金"}, {"zhang'wen'qian", "张雯倩"}, {"kuai'dian'lai", "快巅莱"}, {"ming'tian'xia", "铭甜夏"}, {"qu'shen'zhen", "渠神珍"}, {"you'dian'du", "幼癫杜"}, {"ti'shang", "啼殇"}, {"duo'de", "舵嘚"}, {"shang'de", "熵嘚"}};
    std::string dirs[] = {base + "/a", base + "/b"}; for (auto &d : dirs) fs::create_directories(d);
    int at = 0, bad = 0, gone = 0, checks = 0; auto s = open(dirs[0], true); std::map<std::string, bool> has[2];
    std::string trail;
    for (int i = 0; i < rounds; ++i) {
        const auto &w = words[r() % 12]; const unsigned op = r() % 7; char note[200] = "";
        if (op <= 1) { int ok = msime_user_add_word(s, w.k, w.t); if (ok) has[at][w.t] = true; snprintf(note, 200, "add %s", w.t); }
        else if (op == 2 && has[at][w.t]) { msime_user_remove_word(s, w.t); has[at][w.t] = false; snprintf(note, 200, "remove %s", w.t); }
        else if (op == 3 && has[at][w.t]) { msime_dictionary_delete(s, 0, w.k, w.t); has[at][w.t] = false; snprintf(note, 200, "dictdelete %s", w.t); }
        else if (op == 4) { msime_save_user_dictionary(s); at = 1 - at; msime_set_user_data(s, dirs[at].c_str()); snprintf(note, 200, "switch %d", at); }
        else if (op == 5) { std::string c = std::string("ting'duo'de\t停躲得\t5000\n"); msime_dictionary_import(s, 0, c.c_str(), 0); snprintf(note, 200, "import"); }
        else if (op == 6 && r() % 6 == 0) { msime_clear_user_data(s); has[at].clear(); snprintf(note, 200, "clear"); }
        trail += std::string(note) + ";";
        const std::string k = keys[r() % 10];
        const std::string got = everything(s, k);
        for (auto &x : words) if (!has[at][x.t] && got.find(x.t) != std::string::npos) { ++gone; printf("GONE-WORD %s shown for %s after %s\n", x.t, k.c_str(), note); }
        msime_clear(s); msime_save_user_dictionary(s);
        fs::remove_all(base + "/copy"); fs::copy(dirs[at], base + "/copy", fs::copy_options::recursive);
        auto f = open(base + "/copy", true); const std::string want = everything(f, k); msime_destroy(f); ++checks;
        if (got != want) { ++bad; if (bad <= 12) printf("STALE op=%s keys=%s\n   got  %.400s\n   want %.400s\n", note, k.c_str(), got.c_str(), want.c_str()); }
    }
    printf("CACHE seed=%u checks=%d stale=%d gone=%d\n", seed, checks, bad, gone); msime_destroy(s); fs::remove_all(base);
}
static void learn(const char *path) {
    std::ifstream f(path); std::string line; std::map<std::string, bool> seen;
    auto s = open("", true);
    while (std::getline(f, line)) {
        std::istringstream in(line); std::string cat, cfg, keys, want;
        std::getline(in, cat, '\t'); std::getline(in, cfg, '\t'); std::getline(in, keys, '\t'); std::getline(in, want, '\t');
        if (cfg != "default" || seen[keys]) continue; seen[keys] = true;
        msime_clear_user_data(s); msime_clear(s); for (char c : keys) msime_input_letter(s, c);
        if (!msime_candidate_count(s)) continue;
        const std::string top = msime_candidate_text(s, 0), pre = msime_preedit(s), src = msime_candidate_source(s, 0);
        msime_select(s, 0); const std::string ex = msime_dictionary_export(s, 0) ? msime_dictionary_export(s, 0) : "";
        std::string first = everything(s, keys); std::string flat = ex; std::replace(flat.begin(), flat.end(), '\n', ';');
        const std::string browse = msime_dictionary_browse(s, 0, "", 0, 5); std::string b = browse; std::replace(b.begin(), b.end(), '\n', ';'); std::replace(b.begin(), b.end(), '\t', ' ');
        printf("LEARN\t%s\t%s\t%s\t%s\tcount=%d\t%.200s\t%.200s\tagain=%.120s\n", keys.c_str(), src.c_str(), top.c_str(), pre.c_str(), msime_user_word_count(s), b.c_str(), flat.c_str(), first.c_str());
    }
}
static void prefixes(const char *path) {
    std::ifstream f(path); std::string line; auto s = open("", true);
    while (std::getline(f, line)) {
        std::istringstream in(line); std::string cat, cfg, keys, want;
        std::getline(in, cat, '\t'); std::getline(in, cfg, '\t'); std::getline(in, keys, '\t'); std::getline(in, want, '\t');
        if (cfg != "default") continue;
        for (int touch = 0; touch < 2; ++touch) { std::mt19937 r((unsigned)keys.size() * 31 + touch); std::normal_distribution<double> d(0, .15); msime_clear(s); std::string at;
            for (char c : keys) { if (touch) { double dx = std::clamp(d(r), -.45, .45), dy = std::clamp(d(r), -.6, .6); land(s, c, dx, dy); } msime_input_letter(s, c); at += c; printf("P\t%s\t%d\t%s\t%s\t%s\t%s\n", cat.c_str(), touch, keys.c_str(), at.c_str(), tops(s, 1).c_str(), std::string(msime_preedit(s)).c_str()); } }
    }
}
static void learn2() {
    const char *keys[] = {"tinhduodr", "zhrnhtidhang", "spotify", "huhehte", "dakaiwifi", "kaivpnba", "wokenychidaole", "lushngyoudianduche", "wangwuqqcom", "zhuangwindows"};
    for (const char *k : keys) { std::filesystem::remove_all("l2-" + tag); auto s = open("l2-" + tag, true);
        for (int i = 0; i < 3; ++i) {
            everything(s, k); if (!msime_candidate_count(s)) break; const std::string pre = msime_preedit(s), src = msime_candidate_source(s, 0), top = msime_candidate_text(s, 0); std::string full = pre; full.erase(std::remove(full.begin(), full.end(), ' '), full.end());
            msime_select(s, 0); const int words = msime_user_word_count(s); std::string list; for (int w = 0; w < words; ++w) { list += std::string(msime_user_word_key(s, w)) + "="; list += std::string(msime_user_word_text(s, w)) + " "; }
            const std::string ex = [&] { const char *e = msime_dictionary_export(s, 0); std::string t = e ? e : ""; std::replace(t.begin(), t.end(), '\n', ';'); return t; }();
            const std::string later = everything(s, full), typed = everything(s, k);
            printf("L2 %s #%d %s %s [%s] words=%d %s| export %s| full-> %.90s | keys-> %.90s\n", k, i, src.c_str(), top.c_str(), pre.c_str(), words, list.c_str(), ex.c_str(), later.c_str(), typed.c_str()); msime_clear(s); }
        everything(s, k); int at = -1; for (int i = 1; i < msime_candidate_count(s); ++i) if (msime_candidate_consumed(s, i) == (int)strlen(k)) { at = i; break; }
        if (at > 0) { const std::string t = msime_candidate_text(s, at); msime_select(s, at); printf("L2 %s picked %s then %.90s\n", k, t.c_str(), everything(s, k).c_str()); }
        msime_destroy(s); }
}
static void neural() {
    auto s = open("", true); auto sent = load_long(); std::mt19937 r(4); Lat a{"key", {}, {}, 0}, b{"prepare", {}, {}, 0};
    for (size_t i = 0; i + 3 < sent.size(); i += 4) { std::string k = (sent[i] + sent[i+1] + sent[i+2] + sent[i+3]).substr(0, 60); msime_clear(s); std::string at;
        for (char c : k) { if (r() % 9 == 0) c = 'a' + r() % 26; at += c; auto t = Clock::now(); msime_input_letter(s, c); a.add(ms(t), at); t = Clock::now(); auto *j = msime_neural_prepare(s, 1, 1); b.add(ms(t), at); if (j) msime_neural_job_free(j); } }
    a.print(); b.print();
}
int main(int c, char **v) {
    setvbuf(stdout, nullptr, _IOLBF, 0);
    dict = MSIME_ROOT "/app/src/main/assets/dict"; tag = v[1]; const std::string mode = v[2];
    std::ifstream o(MSIME_ROOT "/tests/red288/options.txt"); std::string k; int x; while (o >> k >> x) defaults.push_back({k, x});
    const std::string cs = MSIME_ROOT "/tests/red288/cases.tsv";
    if (mode == "cases") cases(cs.c_str());
    if (mode == "perf") { perf(true); perf(false); }
    if (mode == "crash") crash((unsigned)atoi(v[3]), atoi(v[4]));
    if (mode == "cache") cache((unsigned)atoi(v[3]), atoi(v[4]));
    if (mode == "neural") neural();
    if (mode == "learn2") learn2();
    if (mode == "prefix") prefixes(cs.c_str());
    if (mode == "learn") learn(cs.c_str());
}
