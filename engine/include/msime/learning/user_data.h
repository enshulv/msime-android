#pragma once

#include "msime/learning/files.h"
#include "msime/learning/quick_phrases.h"
#include "msime/learning/user_dictionary.h"

#include <memory>
#include <mutex>
#include <string>
#include <string_view>

namespace msime {
namespace learning {

class UserData {
  public:
    static std::shared_ptr<UserData> open(const std::string &directory);
    static std::shared_ptr<UserData> open(const std::string &directory, std::shared_ptr<Files> files);

    ~UserData();
    UserData(const UserData &) = delete;
    UserData &operator=(const UserData &) = delete;

    UserDictionary &words() { return words_; }
    QuickPhrases &phrases() { return phrases_; }

    bool import_user_dictionary(const std::string &legacy_path);
    bool import_quick_phrases(std::string_view lines);

  private:
    UserData(std::unique_ptr<UserJournal> journal, std::shared_ptr<Files> files);

    std::shared_ptr<Files> files_;
    std::unique_ptr<UserJournal> journal_;
    UserDictionary words_;
    QuickPhrases phrases_;
    std::mutex imports_;
};

} // namespace learning
} // namespace msime
