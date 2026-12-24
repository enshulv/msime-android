#include "msime/learning/files.h"

#include <cstdio>
#include <filesystem>

#if defined(_WIN32)
#include <io.h>
#else
#include <fcntl.h>
#include <unistd.h>
#endif

namespace msime {
namespace learning {

namespace {

namespace fs = std::filesystem;

bool put(const std::string &path, std::string_view bytes, const char *mode) {
    std::FILE *file = std::fopen(path.c_str(), mode);
    if (!file) return false;
    std::setvbuf(file, nullptr, _IONBF, 0);
    const bool written = std::fwrite(bytes.data(), 1, bytes.size(), file) == bytes.size();
    return std::fclose(file) == 0 && written;
}

class SystemFiles : public Files {
  public:
    ReadResult read(const std::string &path, std::string &content) override {
        content.clear();
        std::error_code error;
        const fs::file_status status = fs::status(path, error);
        if (status.type() == fs::file_type::not_found) return ReadResult::Missing;
        if (!fs::is_regular_file(status)) return ReadResult::Failed;
        std::FILE *file = std::fopen(path.c_str(), "rb");
        if (!file) return ReadResult::Failed;
        const auto size = fs::file_size(path, error);
        if (!error) content.reserve(static_cast<size_t>(size));
        char buffer[1 << 16];
        size_t count = 0;
        while ((count = std::fread(buffer, 1, sizeof(buffer), file)) > 0) content.append(buffer, count);
        const bool failed = std::ferror(file) != 0;
        std::fclose(file);
        return failed ? ReadResult::Failed : ReadResult::Ok;
    }

    bool append(const std::string &path, std::string_view bytes) override { return put(path, bytes, "ab"); }

    bool write(const std::string &path, std::string_view bytes) override { return put(path, bytes, "wb"); }

    bool sync(const std::string &path) override {
#if defined(_WIN32)
        std::FILE *file = std::fopen(path.c_str(), "ab");
        if (!file) return false;
        const bool synced = _commit(_fileno(file)) == 0;
        return std::fclose(file) == 0 && synced;
#else
        const int descriptor = ::open(path.c_str(), O_RDONLY);
        if (descriptor < 0) return false;
        const bool synced = ::fsync(descriptor) == 0;
        return ::close(descriptor) == 0 && synced;
#endif
    }

    bool rename(const std::string &from, const std::string &to) override {
        std::error_code error;
        fs::rename(from, to, error);
        return !error;
    }

    bool remove(const std::string &path) override {
        std::error_code error;
        return fs::remove(path, error) && !error;
    }

    bool make_directory(const std::string &path) override {
        std::error_code error;
        fs::create_directories(path, error);
        return !error;
    }

    std::vector<std::string> list(const std::string &directory) override {
        std::vector<std::string> names;
        std::error_code error;
        for (fs::directory_iterator it(directory, error), end; !error && it != end; it.increment(error)) {
            if (it->is_regular_file(error)) names.push_back(it->path().filename().string());
        }
        return names;
    }
};

} // namespace

std::shared_ptr<Files> system_files() {
    return std::make_shared<SystemFiles>();
}

} // namespace learning
} // namespace msime
