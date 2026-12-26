#include "store_support.h"

#include "learning/selection.h"
#include "msime/learning/user_data.h"

#include <mutex>
#include <thread>

namespace {

struct ThreadedFiles : store_test::MemoryFiles {
    std::recursive_mutex mutex;
    std::thread::id caller = std::this_thread::get_id();
    int forced_on_caller = 0;
    int rewritten_by_caller = 0;

    msime::learning::ReadResult read(const std::string &path, std::string &content) override {
        const std::lock_guard<std::recursive_mutex> lock(mutex);
        return MemoryFiles::read(path, content);
    }
    bool append(const std::string &path, std::string_view bytes) override {
        const std::lock_guard<std::recursive_mutex> lock(mutex);
        return MemoryFiles::append(path, bytes);
    }
    bool write(const std::string &path, std::string_view bytes) override {
        const std::lock_guard<std::recursive_mutex> lock(mutex);
        if (std::this_thread::get_id() == caller) ++rewritten_by_caller;
        return MemoryFiles::write(path, bytes);
    }
    bool sync(const std::string &path) override {
        const std::lock_guard<std::recursive_mutex> lock(mutex);
        if (std::this_thread::get_id() == caller) ++forced_on_caller;
        return MemoryFiles::sync(path);
    }
};

void a_batch_of_words_is_neither_forced_nor_rewritten_on_the_caller() {
    auto files = std::make_shared<ThreadedFiles>();
    auto data = msime::learning::UserData::open("u", files, {});
    for (int i = 0; i < 500; ++i) {
        CHECK(msime::learning::add_word(data->words(), "ni", "词" + std::to_string(i), 1));
    }
    CHECK(data->words().size() == 500);
    CHECK(files->forced_on_caller == 0);
    CHECK(files->rewritten_by_caller == 0);
}

bool listed(MsimeSession *s, const std::string &word) {
    for (int i = 0; i < msime_user_word_count(s); ++i) {
        if (word == msime_user_word_text(s, i)) return true;
    }
    return false;
}

void a_word_the_page_deletes_stays_deleted_when_the_keyboard_learns(int argc, char **argv) {
    Fixture keyboard(argc, argv, "shared");
    MsimeSession *page = msime_create();
    CHECK(msime_init(page, (keyboard.dict_dir + "/pinyin.msd").c_str(), (keyboard.dict_dir + "/english.msd").c_str(),
                     keyboard.user_data.c_str()) == 1);
    CHECK(msime_user_add_word(keyboard.s, "ni", "甲乙") == 1);
    CHECK(listed(page, "甲乙"));
    CHECK(msime_user_remove_word(page, "甲乙") == 1);
    msime_destroy(page);

    type_letters(keyboard.s, "shijie");
    msime_select(keyboard.s, 1);
    msime_save_user_dictionary(keyboard.s);
    CHECK(!listed(keyboard.s, "甲乙"));
    type_letters(keyboard.s, "ni");
    CHECK(!has_candidate(keyboard.s, "甲乙"));
}

} // namespace

int main(int argc, char **argv) {
    a_batch_of_words_is_neither_forced_nor_rewritten_on_the_caller();
    a_word_the_page_deletes_stays_deleted_when_the_keyboard_learns(argc, argv);
    return report();
}
