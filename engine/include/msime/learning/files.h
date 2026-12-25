#pragma once

#include <memory>
#include <string>
#include <string_view>
#include <vector>

namespace msime {
namespace learning {

enum class ReadResult { Ok, Missing, Failed };

class Files {
  public:
    virtual ~Files() = default;
    virtual ReadResult read(const std::string &path, std::string &content) = 0;
    virtual bool append(const std::string &path, std::string_view bytes) = 0;
    virtual bool write(const std::string &path, std::string_view bytes) = 0;
    virtual bool sync(const std::string &path) = 0;
    virtual bool rename(const std::string &from, const std::string &to) = 0;
    virtual bool remove(const std::string &path) = 0;
    virtual bool make_directory(const std::string &path) = 0;
    virtual std::vector<std::string> list(const std::string &directory) = 0;
};

std::shared_ptr<Files> system_files();

} // namespace learning
} // namespace msime
