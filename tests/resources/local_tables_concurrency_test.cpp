#include "msime/resources/local_tables.h"
#include "support.h"

#include <atomic>
#include <fstream>
#include <thread>
#include <vector>

int main() {
    const std::filesystem::path dir = std::filesystem::temp_directory_path() / "msime_local_tables_concurrency";
    std::filesystem::create_directories(dir);
    constexpr int kEntries = 20000;
    {
        std::ofstream catalog(dir / "emoji_catalog.tsv");
        std::ofstream keys(dir / "emoji.tsv");
        for (int i = 0; i < kEntries; ++i) {
            catalog << 'e' << i << "\tall\n";
            keys << 'k' << i << "\te" << i << '\n';
        }
    }
    constexpr int kThreads = 8;
    std::atomic<int> waiting{kThreads};
    std::vector<std::thread> threads;
    for (int i = 0; i < kThreads; ++i) {
        threads.emplace_back([&] {
            --waiting;
            while (waiting > 0) std::this_thread::yield();
            msime::load_local_tables(dir.string());
        });
    }
    for (std::thread &thread : threads) thread.join();
    CHECK(msime::emoji_category_count() == 1);
    CHECK(msime::emoji_category_items(0, 10 * kEntries).size() == static_cast<size_t>(kEntries));
    std::filesystem::remove_all(dir);
    return report();
}
