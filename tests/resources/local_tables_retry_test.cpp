#include "msime/resources/local_tables.h"
#include "support.h"

#include <fstream>

int main() {
    const std::filesystem::path dir = std::filesystem::temp_directory_path() / "msime_local_tables_retry";
    std::filesystem::remove_all(dir);
    std::filesystem::create_directories(dir);
    std::ofstream(dir / "emoji_catalog.tsv") << "a\tall\nb\tall\n";

    msime::load_local_tables(dir.string());
    CHECK(!msime::local_tables_loaded());
    CHECK(msime::emoji_category_items(0, 100).size() == 2);
    msime::load_local_tables(dir.string());
    CHECK(msime::emoji_category_items(0, 100).size() == 2);

    std::ofstream(dir / "emoji.tsv") << "xiao\ta\n";
    msime::load_local_tables(dir.string());
    CHECK(msime::local_tables_loaded());
    CHECK(msime::emoji_category_count() == 1);
    CHECK(msime::emoji_category_items(0, 100).size() == 2);
    std::filesystem::remove_all(dir);
    return report();
}
