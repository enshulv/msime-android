#include "handwriting/model_file.h"

#include <cmath>
#include <cstdint>
#include <cstring>
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

namespace msime::handwriting {
namespace {

constexpr uint32_t kMagic = 0xef71821u;
constexpr uint32_t kVersion = 1;
constexpr size_t kHeaderSize = 12;
constexpr size_t kLabelSize = 16;
constexpr size_t kFeatureSize = 8;
constexpr size_t kSmallestClass = kLabelSize + sizeof(float) + kFeatureSize;
constexpr size_t kLargestModel = 128u << 20;

uint32_t read_u32(const char *at) {
    const auto *bytes = reinterpret_cast<const unsigned char *>(at);
    return bytes[0] | (bytes[1] << 8) | (bytes[2] << 16) | (static_cast<uint32_t>(bytes[3]) << 24);
}

bool is_finite_float(const char *at) {
    const uint32_t bits = read_u32(at);
    float value = 0;
    std::memcpy(&value, &bits, sizeof value);
    return std::isfinite(value);
}

} // namespace

std::unique_ptr<ModelFile> ModelFile::open(const char *path) {
    if (!path) return nullptr;
    const int descriptor = ::open(path, O_RDONLY | O_CLOEXEC);
    if (descriptor < 0) return nullptr;
    struct stat info {};
    void *mapped = MAP_FAILED;
    size_t size = 0;
    if (::fstat(descriptor, &info) == 0 && info.st_size > 0 && static_cast<size_t>(info.st_size) <= kLargestModel) {
        size = static_cast<size_t>(info.st_size);
        mapped = ::mmap(nullptr, size, PROT_READ, MAP_PRIVATE, descriptor, 0);
    }
    ::close(descriptor);
    if (mapped == MAP_FAILED) return nullptr;
    return std::unique_ptr<ModelFile>(new ModelFile(static_cast<const char *>(mapped), size));
}

ModelFile::~ModelFile() {
    ::munmap(const_cast<char *>(data_), size_);
}

bool is_well_formed_model(const char *data, size_t size) {
    if (size < kHeaderSize) return false;
    if ((read_u32(data) ^ kMagic) != size || read_u32(data + 4) != kVersion) return false;
    const size_t classes = read_u32(data + 8);
    if (classes == 0 || classes > (size - kHeaderSize) / kSmallestClass) return false;

    size_t at = kHeaderSize;
    for (size_t i = 0; i < classes; ++i) {
        if (size - at < kSmallestClass) return false;
        const char *label = data + at;
        if (label[0] == '\0' || !std::memchr(label, '\0', kLabelSize)) return false;
        at += kLabelSize;
        if (!is_finite_float(data + at)) return false;
        at += sizeof(float);
        for (;;) {
            if (size - at < kFeatureSize) return false;
            const bool last = read_u32(data + at) == UINT32_MAX;
            if (!is_finite_float(data + at + 4)) return false;
            at += kFeatureSize;
            if (last) break;
        }
    }
    return at == size;
}

} // namespace msime::handwriting
