#include "session_support.h"

#include <algorithm>
#include <chrono>
#include <cstdlib>

int main() {
    const char *path = std::getenv("MSIME_JAPANESE_DICT");
    if (!path) {
        std::printf("MSIME_JAPANESE_DICT is not set; skipped\n");
        return 0;
    }
    Japanese jp(nullptr);
    CHECK(jp.words.load(path));

    const std::pair<const char *, const char *> first[] = {
        {"nihongo", "日本語"},
        {"watashiha", "私は"},
        {"kyouhaiitenkidesune", "今日はいい天気ですね"},
        {"toukyouniikimasu", "東京に行きます"},
        {"gakkou", "学校"},
        {"arigatou", "ありがとう"},
        {"shin'you", "信用"},
        {"hashi", "はし"},
        {"konpyu-ta-", "コンピューター"},
        {"nihong", "日本語"},
    };
    for (const auto &[keys, word] : first) {
        jp.retype(keys);
        const std::vector<std::string> got = jp.texts(8);
        if (got.empty() || got.front() != word) {
            std::printf("FAIL %s want %s got", keys, word);
            for (const auto &text : got) std::printf(" %s", text.c_str());
            std::printf("\n");
            ++g_failures;
        }
    }
    const auto show = [&](const char *keys) {
        jp.retype(keys);
        std::printf("%s:", keys);
        for (const auto &text : jp.texts(8)) std::printf(" %s", text.c_str());
        std::printf("\n");
    };
    show("nihongo");
    CHECK(jp.index_of("にほんご") == 5);
    show("hashi");
    for (const char *word : {"ハシ", "橋", "箸"}) CHECK(jp.index_of(word) >= 0 && jp.index_of(word) < 6);
    show("kitte");
    CHECK_TEXTS(jp, 2, "切って", "切手");
    show("tabema");
    CHECK(jp.index_of("食べます") == 1);
    show("ohayougozai");
    CHECK(jp.index_of("おはようございます") == 1);

    std::vector<double> times;
    for (const char *sentence : {"kyouhaiitenkidesune", "watashihanihongonobenkyouwoshiteimasu", "kakikukekokakikukeko",
                                 "shoushoushoushoushou", "toukyouniikimasu"}) {
        jp.session.clear_composition();
        for (const char *key = sentence; *key; ++key) {
            const auto start = std::chrono::steady_clock::now();
            jp.session.input_letter(*key);
            times.push_back(
                std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - start).count());
        }
    }
    std::sort(times.begin(), times.end());
    std::printf("keys %zu p50 %.2f ms p95 %.2f ms max %.2f ms\n", times.size(), times[times.size() / 2],
                times[times.size() * 95 / 100], times.back());
    return report();
}
