#include "msime/resources/japanese_dictionary.h"

#include <cstring>
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

namespace msime {

namespace {

constexpr char kMagic[8] = {'M', 'S', 'J', 'P', 'D', 'I', 'C', '1'};
constexpr uint32_t kVersion = 1;
constexpr size_t kHeaderSize = 88;
constexpr size_t kReadingSize = 12;
constexpr size_t kEntrySize = 12;
constexpr size_t kGroupSize = 12;
constexpr size_t kReferenceSize = 8;

} // namespace

JapaneseDictionary::~JapaneseDictionary() {
    close();
}

void JapaneseDictionary::close() {
    if (data_) ::munmap(const_cast<unsigned char *>(data_), size_);
    data_ = nullptr;
    size_ = 0;
}

bool JapaneseDictionary::load(const std::string &path) {
    close();
    const int file = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (file < 0) return false;
    struct stat info {};
    if (::fstat(file, &info) != 0 || info.st_size < static_cast<off_t>(kHeaderSize)) {
        ::close(file);
        return false;
    }
    size_ = static_cast<size_t>(info.st_size);
    void *mapped = ::mmap(nullptr, size_, PROT_READ, MAP_PRIVATE, file, 0);
    ::close(file);
    if (mapped == MAP_FAILED) {
        size_ = 0;
        return false;
    }
    data_ = static_cast<const unsigned char *>(mapped);
    if (parse()) return true;
    close();
    return false;
}

uint16_t JapaneseDictionary::u16(size_t offset) const {
    return static_cast<uint16_t>(data_[offset] | (data_[offset + 1] << 8));
}

uint32_t JapaneseDictionary::u32(size_t offset) const {
    return static_cast<uint32_t>(u16(offset)) | (static_cast<uint32_t>(u16(offset + 2)) << 16);
}

bool JapaneseDictionary::parse() {
    if (std::memcmp(data_, kMagic, sizeof(kMagic)) != 0 || u32(8) != kVersion || u32(12) != size_) return false;
    classes_ = u32(16);
    size_t field = 20;
    auto section = [&](Section &out, size_t record) {
        out.offset = u32(field);
        out.count = u32(field + 4);
        field += 8;
        return out.offset <= size_ && out.count <= (size_ - out.offset) / record;
    };
    Section matrix;
    if (classes_ == 0 || classes_ > 0xFFFF || !section(matrix, 2) || matrix.count != classes_ * classes_) return false;
    matrix_ = matrix.offset;
    return section(readings_, kReadingSize) && section(entries_, kEntrySize) && section(strings_, 1) &&
           section(groups_, kGroupSize) && section(references_, kReferenceSize) &&
           section(auxiliaries_, kReferenceSize) && section(notice_, 1);
}

std::string_view JapaneseDictionary::text(size_t offset, size_t length) const {
    if (offset > strings_.count || length > strings_.count - offset) return {};
    return {reinterpret_cast<const char *>(data_) + strings_.offset + offset, length};
}

std::string_view JapaneseDictionary::notice() const {
    if (!data_) return {};
    return {reinterpret_cast<const char *>(data_) + notice_.offset, notice_.count};
}

std::string_view JapaneseDictionary::reading(size_t index) const {
    if (index >= readings_.count) return {};
    const size_t record = readings_.offset + index * kReadingSize;
    return text(u32(record), u16(record + 4));
}

size_t JapaneseDictionary::entry_count_of(size_t index) const {
    if (index >= readings_.count) return 0;
    const size_t record = readings_.offset + index * kReadingSize;
    const size_t count = u16(record + 6);
    const size_t first = u32(record + 8);
    return first <= entries_.count && count <= entries_.count - first ? count : 0;
}

JapaneseEntry JapaneseDictionary::entry(size_t index, size_t nth) const {
    if (nth >= entry_count_of(index)) return {};
    const size_t record = entries_.offset + (u32(readings_.offset + index * kReadingSize + 8) + nth) * kEntrySize;
    return {reading(index), text(u32(record), u16(record + 4)), u16(record + 6), u16(record + 8),
            static_cast<int16_t>(u16(record + 10))};
}

JapaneseReadings JapaneseDictionary::starting_with(std::string_view prefix) const {
    auto bound = [&](auto before) {
        size_t low = 0;
        size_t high = readings_.count;
        while (low < high) {
            const size_t middle = low + (high - low) / 2;
            if (before(reading(middle).substr(0, prefix.size()))) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    };
    return {bound([&](std::string_view head) { return head < prefix; }),
            bound([&](std::string_view head) { return head <= prefix; })};
}

bool JapaneseDictionary::find(std::string_view wanted, size_t &index) const {
    index = starting_with(wanted).first;
    return index < readings_.count && reading(index) == wanted;
}

JapaneseEntry JapaneseDictionary::referenced(size_t offset) const {
    return entry(u32(offset), u32(offset + 4));
}

JapaneseDictionary::Section JapaneseDictionary::group_of(uint32_t first_character) const {
    for (size_t i = 0; i < groups_.count; ++i) {
        const size_t record = groups_.offset + i * kGroupSize;
        if (u32(record) != first_character) continue;
        const size_t first = u32(record + 4);
        const size_t count = u32(record + 8);
        if (first > references_.count || count > references_.count - first) return {};
        return {first, count};
    }
    return {};
}

size_t JapaneseDictionary::common_count(uint32_t first_character) const {
    return data_ ? group_of(first_character).count : 0;
}

JapaneseEntry JapaneseDictionary::common(uint32_t first_character, size_t nth) const {
    const Section group = group_of(first_character);
    if (nth >= group.count) return {};
    return referenced(references_.offset + (group.offset + nth) * kReferenceSize);
}

size_t JapaneseDictionary::auxiliary_count() const {
    return data_ ? auxiliaries_.count : 0;
}

JapaneseEntry JapaneseDictionary::auxiliary(size_t nth) const {
    if (nth >= auxiliary_count()) return {};
    return referenced(auxiliaries_.offset + nth * kReferenceSize);
}

int JapaneseDictionary::connection(uint16_t right, uint16_t left) const {
    if (!data_ || right >= classes_ || left >= classes_) return 0;
    return static_cast<int16_t>(u16(matrix_ + (static_cast<size_t>(right) * classes_ + left) * 2));
}

} // namespace msime
